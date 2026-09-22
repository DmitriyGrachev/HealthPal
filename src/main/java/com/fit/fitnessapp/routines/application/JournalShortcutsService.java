package com.fit.fitnessapp.routines.application;
import com.fit.fitnessapp.routines.JournalShortcuts;
import com.fit.fitnessapp.routines.application.port.out.ShortcutsRepository;
import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.nutrition.NutritionJournal;
import com.fit.fitnessapp.workout.WorkoutJournal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import java.time.*;
import java.util.*;
@Service
public class JournalShortcutsService implements JournalShortcuts {
    private final ShortcutsRepository repository;private final NutritionJournal nutrition;private final WorkoutJournal workouts;private final OwnerContextQuery owners;private final Clock clock;
    public JournalShortcutsService(ShortcutsRepository repository,NutritionJournal nutrition,WorkoutJournal workouts,OwnerContextQuery owners,Clock clock){this.repository=repository;this.nutrition=nutrition;this.workouts=workouts;this.owners=owners;this.clock=clock;}
    @Transactional(readOnly=true) public List<Template> templates(Long owner){return repository.templates(owner);}
    @Transactional(readOnly=true) public Draft draft(Long owner,UUID id){var value=required(owner,id);var today=today(owner);return new Draft(value.meal()==null?null:value.meal().on(today),value.workout()==null?null:value.workout().on(today));}
    @Transactional(readOnly=true) public List<Food> foods(Long owner){
        var values=new LinkedHashMap<UUID,Food>();
        for(var id:repository.favorites(owner))nutrition.food(owner,id).ifPresent(food->values.put(id,new Food(food,true)));
        for(var food:nutrition.foods(owner,""))values.putIfAbsent(food.id(),new Food(food,false));
        return List.copyOf(values.values());
    }
    @Transactional(readOnly=true) public Recent recent(Long owner){var today=today(owner);var from=today.minusDays(30);
        return new Recent(nutrition.meals(owner,from,today).stream().sorted(Comparator.comparing((NutritionJournal.Meal m)->m.draft().date()).reversed().thenComparing(NutritionJournal.Meal::id)).limit(10).toList(),
                workouts.list(owner,from,today).stream().filter(WorkoutJournal.Entry::counted).sorted(Comparator.comparing((WorkoutJournal.Entry e)->e.draft().date()).reversed().thenComparing(WorkoutJournal.Entry::key)).limit(10).toList(),from,today);
    }
    @Transactional public Receipt execute(Long owner,UUID epoch,Command c){
        if(c==null || c.commandId()==null || c.action()==null)fail("INVALID_TEMPLATE");
        if(owner==null || epoch==null || !repository.lock(owner,epoch))fail("NOT_FOUND");
        String hash=hash(c);var old=repository.prior(owner,c.commandId());
        if(old.isPresent()){if(!old.get().fingerprint().equals(hash))fail("COMMAND_ID_REUSED");return old.get().receipt();}
        UUID id;long version;
        if(c.action()==Action.SET_FAVORITE){
            if(c.foodId()==null || c.favorite()==null || c.name()!=null || c.meal()!=null || c.workout()!=null || c.targetId()!=null || c.expectedVersion()!=null)fail("INVALID_TEMPLATE");
            if(c.favorite()){
                if(nutrition.food(owner,c.foodId()).isEmpty())fail("NOT_FOUND");
                var favorites=repository.favorites(owner);if(!favorites.contains(c.foodId()) && favorites.size()>=100)fail("SHORTCUT_LIMIT");
            }
            repository.favorite(owner,c.foodId(),c.favorite());id=c.foodId();version=0;
        }else{
            if(c.foodId()!=null || c.favorite()!=null)fail("INVALID_TEMPLATE");
            Template before=c.targetId()==null?null:required(owner,c.targetId());
            if(before==null?c.expectedVersion()!=null:c.expectedVersion()==null || c.expectedVersion()!=before.version())fail("VERSION_CONFLICT");
            id=before==null?UUID.randomUUID():before.id();version=before==null?1:before.version()+1;
            if(c.action()==Action.DELETE_TEMPLATE){
                if(before==null || c.name()!=null || c.meal()!=null || c.workout()!=null)fail("INVALID_TEMPLATE");repository.delete(owner,id);
            }else{
                if(c.name()==null || c.name().isBlank() || c.name().length()>100 || (c.meal()==null)==(c.workout()==null))fail("INVALID_TEMPLATE");
                if(before!=null && (before.meal()==null)!=(c.meal()==null))fail("INVALID_TEMPLATE");
                if(before==null && repository.templates(owner).size()>=100)fail("SHORTCUT_LIMIT");
                if(c.meal()!=null)c.meal().on(today(owner)).validate();else c.workout().on(today(owner)).validate();
                repository.save(owner,new Template(id,version,c.name().trim(),c.meal(),c.workout()));
            }
        }
        var result=new Receipt(c.commandId(),id,version);repository.record(owner,hash,result);return result;
    }
    private Template required(Long owner,UUID id){return repository.template(owner,id).orElseThrow(()->new IllegalArgumentException("NOT_FOUND"));}
    private LocalDate today(Long owner){return LocalDate.now(clock.withZone(ZoneId.of(owners.read(owner).timeZone())));}
    private static void fail(String code){throw new IllegalArgumentException(code);}
    private static String hash(Command command){try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(JsonMapper.builder().build().writeValueAsBytes(command)));}catch(java.security.NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}}
}
