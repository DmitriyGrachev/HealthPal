package com.fit.fitnessapp.ai.application.service;
import com.fit.fitnessapp.knowledge.context.*;
import com.fit.fitnessapp.nutrition.*;
import com.fit.fitnessapp.workout.WorkoutJournal;
import org.springframework.stereotype.Component;
import java.time.*;
import java.util.*;

@Component
public class JournalContextContributor implements PersonalAnswerContributor {
    private final NutritionJournal nutrition;private final WorkoutJournal workouts;private final ExternalNutritionConnection external;private final Clock clock;
    private final com.fit.fitnessapp.api.journal.JournalOverviewQuery overviews;
    public JournalContextContributor(NutritionJournal nutrition,WorkoutJournal workouts,ExternalNutritionConnection external,Clock clock,com.fit.fitnessapp.api.journal.JournalOverviewQuery overviews){this.nutrition=nutrition;this.workouts=workouts;this.external=external;this.clock=clock;this.overviews=overviews;}
    public List<Item> items(PersonalContextRequest request,String zone){
        var range=range(request.scope().name(),request.fromDate(),request.toDate(),zone);
        LocalDate from=range.from(),to=range.to();
        var result=new ArrayList<Item>();if(!from.isAfter(to))result.add(period(request.owner(),from,to));result.add(catalog(request.owner()));
        result.add(scope(request.owner(),range));
        // Recent days first so a bounded prompt does not discard the most useful days.
        for(var date=to;!date.isBefore(from);date=date.minusDays(1))result.add(day(request.owner(),date));
        return List.copyOf(result);
    }
    public boolean supports(String kind){return Set.of("JOURNAL_PERIOD","JOURNAL_DAY","FOOD_CATALOG","JOURNAL_SCOPE").contains(kind);}
    public Item current(Long owner,PersonalAnswerManifest manifest,PersonalAnswerManifest.Source source){
        if(source.kind().equals("JOURNAL_PERIOD")){var from=LocalDate.ofEpochDay(source.id());return period(owner,from,manifest.scope().equals("NOW")?from.plusDays(6):manifest.toDate());}
        if(source.kind().equals("FOOD_CATALOG"))return catalog(owner);
        if(source.kind().equals("JOURNAL_SCOPE"))return scope(owner,range(manifest.scope(),manifest.fromDate(),manifest.toDate(),manifest.timeZone()));
        return day(owner,LocalDate.ofEpochDay(source.id()));
    }
    private record Range(LocalDate from,LocalDate to,boolean limited) {}
    private Range range(String scope,LocalDate from,LocalDate to,String zone){
        LocalDate today=LocalDate.now(clock.withZone(ZoneId.of(zone)));
        if(scope.equals("NOW")){from=today.minusDays(6);to=today;}
        if(to.isAfter(today))to=today;
        boolean limited=from.isBefore(to.minusDays(30));return new Range(limited?to.minusDays(30):from,to,limited);
    }
    private Item scope(Long owner,Range range){var status=external.status(owner);return new Item("JOURNAL_SCOPE",0,0,Map.of("from",range.from(),"to",range.to(),"limited",range.limited(),"catalogLimit",50,"fatSecretConnected",status.connected(),"fatSecretEnabled",status.enabled(),"fatSecretView","/app/nutrition","externalContentAvailable",false));}
    private Item period(Long owner,LocalDate from,LocalDate to){var value=overviews.read(owner,from,to);return new Item("JOURNAL_PERIOD",from.toEpochDay(),0,Map.of("fromDate",from,"toDate",to,"timeZone",value.timeZone(),"fingerprint",value.fingerprint(),"summary",value.summary(),"days",value.days()));}
    private Item catalog(Long owner){return new Item("FOOD_CATALOG",0,0,Map.of("foods",nutrition.foods(owner,""),"limit",50,"note","Первые 50 продуктов. Для отсутствующего продукта открой каталог; неизвестные КБЖУ не равны нулю."));}
    private Item day(Long owner,LocalDate date){
        var food=nutrition.day(owner,date);var training=workouts.day(owner,date);
        return new Item("JOURNAL_DAY",date.toEpochDay(),food.version(),Map.of("date",date,"nutrition",food,"workouts",training,"note","Пустой журнал не доказывает отсутствие еды или тренировки."));
    }
}
