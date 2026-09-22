package com.fit.fitnessapp.nutrition.application.service;
import com.fit.fitnessapp.nutrition.ExternalNutrition;
import com.fit.fitnessapp.nutrition.ExternalNutrition.*;
import com.fit.fitnessapp.nutrition.NutritionJournal;
import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.nutrition.application.port.out.*;
import com.fit.fitnessapp.nutrition.domain.*;
import com.github.benmanes.caffeine.cache.*;
import org.springframework.stereotype.Service;
import org.springframework.core.env.Environment;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
@Service
public class LocalFatSecretService implements com.fit.fitnessapp.nutrition.ExternalNutritionConnection {
    private final FatSecretApiPort auth;
    private final ExternalNutritionProvider provider;
    private final NutritionCommandPort connections;
    private final ExternalNutritionState store;
    private final NutritionJournal journal;
    private final OwnerContextQuery owners;
    private final Clock clock;
    private final Environment environment;
    private record Pending(Long owner,UUID epoch,UUID generation,String session) {}
    private final Cache<String,Pending> pending=Caffeine.newBuilder().maximumSize(100).expireAfterWrite(Duration.ofMinutes(10)).build();
    public LocalFatSecretService(FatSecretApiPort auth,ExternalNutritionProvider provider,NutritionCommandPort connections,ExternalNutritionState store,NutritionJournal journal,OwnerContextQuery owners,Clock clock,Environment environment) {
        this.auth=auth;this.provider=provider;this.connections=connections;this.store=store;this.journal=journal;this.owners=owners;this.clock=clock;this.environment=environment;
    }
    private boolean enabled(){return environment.getProperty("fatsecret.enabled",Boolean.class,false);}
    private void requireEnabled(){if(!enabled())fail("FATSECRET_DISABLED");}
    public String connect(Long owner,UUID epoch,String session) {
        requireEnabled();if(session==null)fail("FATSECRET_AUTH_EXPIRED");
        UUID generation=store.begin(owner,epoch);
        String url;
        try {url=auth.getAuthUrl(owner);}catch(RuntimeException ex){throw new NutritionJournalFailure("FATSECRET_UNAVAILABLE");}
        String token;
        try {
            URI uri=URI.create(url);
            if(!"https".equals(uri.getScheme()) || !"authentication.fatsecret.com".equals(uri.getHost()) || !"/oauth/authorize".equals(uri.getPath()) || uri.getRawUserInfo()!=null)throw new IllegalArgumentException();
            token=Arrays.stream(uri.getRawQuery().split("&")).filter(p->p.startsWith("oauth_token=")).map(p->URLDecoder.decode(p.substring(12),StandardCharsets.UTF_8)).findFirst().orElseThrow();
            if(token.isBlank() || token.length()>2000)throw new IllegalArgumentException();
        }catch(RuntimeException ex){throw new NutritionJournalFailure("FATSECRET_UNAVAILABLE");}
        store.checkAttempt(owner,epoch,generation);pending.put(token,new Pending(owner,epoch,generation,session));return url;
    }
    public void callback(Long owner,UUID epoch,String session,String token,String verifier) {
        requireEnabled();
        if(token==null || verifier==null || verifier.isBlank() || verifier.length()>2000)fail("FATSECRET_AUTH_EXPIRED");
        var state=pending.getIfPresent(token);
        if(state==null || !state.owner().equals(owner) || !state.epoch().equals(epoch) || !state.session().equals(session))fail("FATSECRET_AUTH_EXPIRED");
        if(!pending.asMap().remove(token,state))fail("FATSECRET_AUTH_EXPIRED");
        store.checkAttempt(owner,epoch,state.generation());
        FatSecretAuthResult result;
        try{result=auth.exchangeToken(token,verifier);}catch(RuntimeException ex){throw new NutritionJournalFailure("FATSECRET_AUTH_EXPIRED");}
        store.complete(owner,epoch,state.generation(),result);
    }
    public void disconnect(Long owner,UUID epoch){store.disconnect(owner,epoch);}
    public Status status(Long owner){UUID connection=store.connectionEpoch(owner);return new Status(enabled(),connection!=null,connection);}
    private FatSecretConnectionSnapshot connection(Long owner){requireEnabled();return connections.getConnectionSnapshot(owner).orElseThrow(()->new NutritionJournalFailure("FATSECRET_NOT_CONNECTED"));}
    private OwnerContextQuery.Owner validateDate(Long owner,LocalDate date){
        var value=owners.read(owner);
        if(date==null || date.isBefore(LocalDate.of(1900,1,1)) || date.isAfter(LocalDate.now(clock.withZone(ZoneId.of(value.timeZone())))))fail("INVALID_PERIOD");
        return value;
    }
    public DayView day(Long owner,LocalDate date){
        var identity=validateDate(owner,date);var connection=connection(owner);
        var entries=provider.readDay(connection.token(),date);var own=journal.day(owner,date);
        var preference=store.preference(owner,date);
        store.checkConnection(owner,identity.lifecycleEpoch(),connection.connectionEpoch());
        return view(date,connection.connectionEpoch(),own,entries,preference);
    }
    private DayView view(LocalDate date,UUID connection,NutritionJournal.Day own,List<Entry> entries,Preference preference){
        boolean review=preference!=null && (!preference.selection().connectionEpoch().equals(connection)
                || preference.selection().mode()==Mode.MIXED && (preference.selection().nativeVersion()!=own.version() || !preference.selection().seenExternalIds().equals(ids(entries))));
        return new DayView(date,connection,clock.instant(),entries.isEmpty()?"EMPTY":"AVAILABLE",own,List.copyOf(entries),preference,review,
                review?null:CombinedNutritionMath.total(own,entries,preference==null?null:preference.selection()));
    }
    private Set<String> ids(List<Entry> entries){return entries.stream().map(Entry::id).collect(Collectors.toSet());}
    public DayView select(Long owner,UUID epoch,Selection selection){
        if(selection==null || selection.date()==null || selection.mode()==null || selection.connectionEpoch()==null || selection.nativeVersion()<0 || selection.expectedVersion()<0
                || selection.excludedNativeIds()==null || selection.excludedExternalIds()==null || selection.seenExternalIds()==null
                || selection.excludedNativeIds().size()>2000 || selection.seenExternalIds().size()>1000 || selection.excludedExternalIds().size()>1000)fail("INVALID_SELECTION");
        if(selection.seenExternalIds().stream().anyMatch(id->id==null || !id.matches("[1-9][0-9]{0,18}")) || !selection.seenExternalIds().containsAll(selection.excludedExternalIds()))fail("INVALID_SELECTION");
        if(!owners.read(owner).lifecycleEpoch().equals(epoch))fail("NOT_FOUND");
        var fresh=day(owner,selection.date());
        if(!fresh.connectionEpoch().equals(selection.connectionEpoch()) || fresh.own().version()!=selection.nativeVersion() || !ids(fresh.entries()).equals(selection.seenExternalIds()))fail("FATSECRET_SELECTION_CHANGED");
        if(!fresh.own().meals().stream().map(NutritionJournal.Meal::id).collect(Collectors.toSet()).containsAll(selection.excludedNativeIds()))fail("INVALID_SELECTION");
        var saved=store.save(owner,epoch,selection);
        store.checkConnection(owner,epoch,selection.connectionEpoch());
        return view(selection.date(),fresh.connectionEpoch(),fresh.own(),fresh.entries(),saved);
    }
    public MonthView month(Long owner,YearMonth month){
        if(month==null)fail("INVALID_PERIOD");var identity=validateDate(owner,month.atDay(1));var connection=connection(owner);
        var days=provider.readMonth(connection.token(),month);store.checkConnection(owner,identity.lifecycleEpoch(),connection.connectionEpoch());
        return new MonthView(month,connection.connectionEpoch(),clock.instant(),List.copyOf(days));
    }
    private static void fail(String code){throw new NutritionJournalFailure(code);}
}
