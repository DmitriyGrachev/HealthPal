package com.fit.fitnessapp.ai.application.service;

import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.nutrition.*;
import com.fit.fitnessapp.workout.*;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

/** Plans contain server-owned commands and immutable previews, never model-owned owner/version fields. */
@Component
public class JournalChatTools implements ChatDomainTools {
    private final NutritionJournal nutrition;private final WorkoutJournal workouts;private final Clock clock;private final ChatCommandPolicy policy;
    public JournalChatTools(NutritionJournal nutrition,WorkoutJournal workouts,Clock clock,ChatCommandPolicy policy){this.nutrition=nutrition;this.workouts=workouts;this.clock=clock;this.policy=policy;}
    private static Map<String,Object> object(Map<String,Object> fields){return Map.of("type","object","properties",fields,"additionalProperties",false);}
    private static Map<String,Object> array(Object items){return Map.of("type","array","items",items,"maxItems",50);}
    private static Map<String,Object> number(String text){return Map.of("type","number","description",text);}
    public List<ChatToolDefinition> definitions(){
        var text=ChatToolSchemas.string("Only explicit owner input. Omit unknown values.");
        var line=object(Map.of("foodId",ChatToolSchemas.string("ID from prepared FOOD_CATALOG, or omit for unknown food."),"name",text,
            "quantity",number("Explicit portion quantity."),"unit",Map.of("type","string","enum",List.of("G","ML","PIECE","SERVING"))));
        var strength=object(Map.of("name",text,"sets",array(object(Map.of("reps",number("Explicit repetitions."),"weightKg",number("Explicit kg only; omit unknown weight."))))));
        var cardio=object(Map.of("name",text,"durationSeconds",number("Explicit duration in seconds."),"distance",number("Explicit distance; omit unknown."),"distanceUnit",Map.of("type","string","enum",List.of("M","KM","MILE"))));
        var common=Map.<String,Object>of("targetId",ChatToolSchemas.string("Exact meal ID or workout key from JOURNAL_DAY. Never guess latest."),"date",ChatToolSchemas.string("Explicit occurrence YYYY-MM-DD, never a future plan."),"title",text,"note",text);
        var meal=new LinkedHashMap<>(common);meal.put("lines",array(line));
        var workout=new LinkedHashMap<>(common);workout.put("exercises",array(strength));workout.put("cardio",array(cardio));
        var result=new ArrayList<ChatToolDefinition>();
        for(String action:List.of("create","update","delete","repeat")){
            result.add(ChatToolSchemas.definition("meal_"+action,"Prepare meal "+action+" for confirmation. Unknown food has unknown nutrients. Repeating does not prove it happened.",meal));
            result.add(ChatToolSchemas.definition("workout_"+action,"Prepare workout "+action+" for confirmation. Record completed events only; imported source is read-only.",workout));
        }
        return List.copyOf(result);
    }
    public void captureVersions(Long owner,ChatToolContext context,Map<String,Long> versions) { /* Versions are captured in canonical snapshots. */ }
    public record Saved(UUID epoch,NutritionJournal.Command meal,WorkoutJournal.Command workout,LocalDate restoreDate) {
        public Saved(UUID epoch,NutritionJournal.Command meal,WorkoutJournal.Command workout){this(epoch,meal,workout,null);}
    }
    public ChatToolPlan normalize(Long owner,UUID id,ChatToolProposal proposal,ChatToolContext context){
        String tool=proposal.name();boolean meal=tool.startsWith("meal_");
        if(definitions().stream().noneMatch(d->d.name().equals(tool)))throw new ChatException("TOOL_NOT_ALLOWED");
        var args=ChatToolSchemas.parse(proposal,meal?Set.of("targetId","date","title","note","lines"):Set.of("targetId","date","title","note","exercises","cardio"));
        String action=tool.substring(tool.indexOf('_')+1);String target=ChatToolSchemas.text(args,"targetId");
        JsonNode selected=null;
        if(!action.equals("create")){
            if(target==null)return missing(tool,"Уточни запись: выбери конкретный приём пищи или тренировку и дату. «Последнюю» запись я не выбираю сам.");
            selected=selected(context,meal,target);
        }else if(target!=null)throw new ChatException("MODEL_TOOL_INVALID");
        if(context.commandText().toLowerCase(Locale.ROOT).matches("(?s).*(?:планирую|собираюсь|хочу съесть|хочу потренироваться|буду есть|буду тренироваться|план тренировки).*"))
            return missing(tool,"Это план или уже выполненное действие? В журнал записываем только то, что произошло.");
        LocalDate today=LocalDate.now(clock.withZone(ZoneId.of(context.prepared().manifest().timeZone())));
        LocalDate date=ChatToolSchemas.date(args,"date");if(date==null)date=policy.dateIn(context.commandText(),today);
        if(action.equals("delete"))date=LocalDate.parse(selected.path("draft").path("date").asString());
        if(date==null)return missing(tool,"Уточни день записи: сегодня, вчера или конкретную дату.");
        if(date.isAfter(today))return missing(tool,"Эта дата ещё не наступила. Подтверди день уже состоявшегося приёма пищи или тренировки.");
        var details=new ArrayList<String>();
        details.add("День: "+date+" · "+context.prepared().manifest().timeZone());
        if(selected!=null)details.add("Было: "+describe(selected.path("draft"),meal));
        String title=ChatToolSchemas.text(args,"title"),note=ChatToolSchemas.text(args,"note");
        if(!args.has("note") && selected!=null)note=selected.path("draft").path("note").asString(null);
        if(title==null && selected!=null)title=selected.path("draft").path("title").asString();
        if(title==null || title.isBlank())return missing(tool,"Как назвать запись?");
        String label=(action.equals("delete")?"Удалить ":action.equals("update")?"Исправить ":action.equals("repeat")?"Повторить ":"Записать ")+(meal?"приём пищи":"тренировку");
        Saved saved;
        if(meal){
            NutritionJournal.Meal previous=selected==null?null:ChatJson.read(selected.toString(),NutritionJournal.Meal.class);
            if(previous!=null){var current=nutrition.meal(owner,previous.id());if(current.version()!=previous.version())throw new ChatException("CONTEXT_CHANGED");
                if(!action.equals("repeat") && !current.origin().equals("HEALTHPAL"))throw new ChatException("READ_ONLY_SOURCE");}
            MealDraft draft=null;
            if(!action.equals("delete")){
                List<MealDraft.Line> lines;
                if(!args.hasNonNull("lines")){if(action.equals("repeat"))lines=previous.draft().lines();else return missing(tool,"Уточни продукты, количество и единицы порций. Для исправления нужен весь состав записи.");}
                else {
                    if(args.get("lines").isArray() && args.get("lines").valueStream().anyMatch(line->!line.hasNonNull("quantity") || !line.hasNonNull("unit")))return missing(tool,"Уточни количество и единицы для каждого продукта, например 150 г или 1 порция.");
                    lines=mealLines(args.get("lines"),context);
                }
                draft=new MealDraft(date,title,note,lines);validate(draft::validate);details.add("Будет: "+describe(ChatJson.MAPPER.valueToTree(draft),true));
            }
            var type=switch(action){case "delete"->NutritionJournal.Action.DELETE_MEAL;case "update"->NutritionJournal.Action.UPDATE_MEAL;default->NutritionJournal.Action.CREATE_MEAL;};
            saved=new Saved(context.prepared().manifest().ownerEpoch(),new NutritionJournal.Command(id,type,type==NutritionJournal.Action.CREATE_MEAL?null:previous.id(),type==NutritionJournal.Action.CREATE_MEAL?null:previous.version(),draft,null,null,null,null),null);
        }else{
            WorkoutJournal.Entry previous=selected==null?null:ChatJson.read(selected.toString(),WorkoutJournal.Entry.class);
            if(previous!=null){var current=workouts.list(owner,previous.draft().date(),previous.draft().date()).stream().filter(e->e.key().equals(previous.key())).findFirst().orElseThrow(()->new ChatException("CONTEXT_CHANGED"));
                if(!current.revision().equals(previous.revision()))throw new ChatException("CONTEXT_CHANGED");if(!action.equals("repeat") && !current.editable())throw new ChatException("READ_ONLY_SOURCE");}
            WorkoutDraft draft=null;
            if(!action.equals("delete")){
                if(!args.hasNonNull("exercises") && !args.hasNonNull("cardio")){
                    if(!action.equals("repeat"))return missing(tool,"Уточни упражнения, подходы и повторы либо длительность кардио. Вес можно оставить неизвестным.");
                    draft=new WorkoutDraft(date,title,note,previous.draft().exercises(),previous.draft().cardio());
                }else{
                    if(args.path("exercises").valueStream().anyMatch(e->!e.hasNonNull("sets") || e.path("sets").isEmpty() || e.path("sets").valueStream().anyMatch(s->!s.hasNonNull("reps"))))return missing(tool,"Уточни подходы и повторы для каждого упражнения. Вес можно оставить неизвестным.");
                    if(args.path("cardio").valueStream().anyMatch(e->!e.hasNonNull("durationSeconds")))return missing(tool,"Уточни длительность кардио.");
                    var json=ChatJson.MAPPER.createObjectNode();json.put("date",date.toString());json.put("title",title);json.put("note",note);
                    json.set("exercises",args.hasNonNull("exercises")?args.get("exercises"):ChatJson.MAPPER.createArrayNode());json.set("cardio",args.hasNonNull("cardio")?args.get("cardio"):ChatJson.MAPPER.createArrayNode());
                    try{draft=ChatJson.read(json.toString(),WorkoutDraft.class);}catch(RuntimeException invalid){throw new ChatException("MODEL_TOOL_INVALID");}
                }
                WorkoutDraft valid=draft;validate(valid::validate);details.add("Будет: "+describe(ChatJson.MAPPER.valueToTree(draft),false));
            }
            var type=switch(action){case "delete"->WorkoutJournal.Action.DELETE;case "update"->WorkoutJournal.Action.UPDATE;default->WorkoutJournal.Action.CREATE;};
            saved=new Saved(context.prepared().manifest().ownerEpoch(),null,new WorkoutJournal.Command(id,type,type==WorkoutJournal.Action.CREATE?null:previous.key(),type==WorkoutJournal.Action.CREATE?null:previous.revision(),draft,null,null,null));
        }
        if(action.equals("repeat"))details.add("Новая запись появится только после подтверждения. Проверь, что действие уже состоялось.");
        saved=new Saved(saved.epoch(),saved.meal(),saved.workout(),selected==null?date:LocalDate.parse(selected.path("draft").path("date").asString()));
        return new ChatToolPlan(tool,ChatJson.write(saved),null,null,null,label,title,date,null,context.prepared().manifest().timeZone(),null,true).withDetails(details);
    }
    private List<MealDraft.Line> mealLines(JsonNode node,ChatToolContext context){
        if(!node.isArray() || node.isEmpty() || node.size()>50)throw new ChatException("MODEL_TOOL_INVALID");
        var result=new ArrayList<MealDraft.Line>();
        for(var raw:node){
            if(!raw.isObject() || !Set.of("foodId","name","quantity","unit").containsAll(raw.propertyNames()))throw new ChatException("MODEL_TOOL_INVALID");
            FoodSpec.Unit unit;BigDecimal quantity;
            try{unit=FoodSpec.Unit.valueOf(ChatToolSchemas.text(raw,"unit"));if(!raw.path("quantity").isNumber())throw new IllegalArgumentException();quantity=raw.get("quantity").decimalValue();}
            catch(RuntimeException invalid){throw new ChatException("MODEL_TOOL_INVALID");}
            String foodId=ChatToolSchemas.text(raw,"foodId");FoodSpec spec;
            if(foodId!=null){
                var food=canonical(context).stream().filter(i->i.path("kind").asString().equals("FOOD_CATALOG")).flatMap(i->i.path("foods").valueStream()).filter(i->i.path("id").asString().equals(foodId)).findFirst().orElseThrow(()->new ChatException("MODEL_TOOL_INVALID"));
                spec=ChatJson.read(food.path("spec").toString(),FoodSpec.class);
            }else{
                String name=ChatToolSchemas.text(raw,"name");if(name==null || name.isBlank())throw new ChatException("MODEL_TOOL_INVALID");
                spec=new FoodSpec(name,BigDecimal.ONE,unit,null,new FoodSpec.Macros(null,null,null,null),FoodSpec.NumberSource.MANUAL);
            }
            var line=new MealDraft.Line(spec,quantity,unit,null);validate(line::validate);result.add(line);
        }
        return List.copyOf(result);
    }
    static List<JsonNode> canonical(ChatToolContext context){
        var data=ChatJson.MAPPER.readTree(context.prepared().input()).path("canonical");return data.isArray()?data.valueStream().toList():List.of();
    }
    private JsonNode selected(ChatToolContext context,boolean meal,String target){
        return canonical(context).stream().filter(i->i.path("kind").asString().equals("JOURNAL_DAY"))
            .flatMap(i->i.path(meal?"nutrition":"workouts").path(meal?"meals":"entries").valueStream())
            .filter(i->i.path(meal?"id":"key").asString().equals(target)).findFirst().orElseThrow(()->new ChatException("MODEL_TOOL_INVALID"));
    }
    private ChatToolPlan missing(String tool,String question){return new ChatToolPlan(tool,null,null,null,null,"Уточнить запись",null,null,null,null,question,true);}
    private static void validate(Runnable operation){try{operation.run();}catch(IllegalArgumentException invalid){throw new ChatException("MODEL_TOOL_INVALID");}}
    private static String describe(JsonNode draft,boolean meal){
        var values=new ArrayList<String>();values.add(draft.path("title").asString()+" · "+draft.path("date").asString());
        if(draft.hasNonNull("note") && !draft.path("note").asString().isBlank())values.add("Заметка: "+draft.path("note").asString());
        if(meal)for(var line:draft.path("lines")){
            var food=line.path("food");var macros=food.path("macros");
            values.add(food.path("name").asString()+" — "+line.path("quantity").asText()+" "+line.path("unit").asString()+"; КБЖУ на "+food.path("basisQuantity").asText()+" "+food.path("basisUnit").asString()+": "+num(macros,"kcal")+" / "+num(macros,"proteinG")+" / "+num(macros,"fatG")+" / "+num(macros,"carbsG")+" ("+food.path("numberSource").asString()+")");
        }else{
            for(var exercise:draft.path("exercises")){var sets=new ArrayList<String>();for(var set:exercise.path("sets"))sets.add(set.path("reps").asText()+" × "+num(set,"weightKg")+" кг");values.add(exercise.path("name").asString()+": "+String.join(", ",sets));}
            for(var cardio:draft.path("cardio"))values.add(cardio.path("name").asString()+": "+cardio.path("durationSeconds").asText()+" сек; расстояние "+num(cardio,"distance")+" "+cardio.path("distanceUnit").asString(""));
        }
        return String.join("; ",values);
    }
    private static String num(JsonNode node,String field){return node.hasNonNull(field)?node.get(field).asText():"неизвестно";}
    public ChatActionOutcome execute(Long owner,ChatToolPlan plan){
        var saved=ChatJson.read(plan.commandJson(),Saved.class);
        try{
            if(saved.meal()!=null){var receipt=nutrition.execute(owner,saved.epoch(),saved.meal());return new ChatActionOutcome(plan.label(),plan.value(),receipt.date(),null,plan.timeZone(),null,null,receipt.commandId(),saved.meal().expectedVersion()==null?0:saved.meal().expectedVersion(),receipt.afterVersion(),receipt.undoable(),new ChatResourceReference("MEAL",null,receipt.targetId().toString(),receipt.date()));}
            var receipt=workouts.execute(owner,saved.epoch(),saved.workout());return new ChatActionOutcome(plan.label(),plan.value(),plan.fromDate(),null,plan.timeZone(),null,null,receipt.commandId(),0,0,receipt.undoable(),new ChatResourceReference("WORKOUT",null,receipt.targetKey(),plan.fromDate()));
        }catch(RuntimeException failure){
            if(Set.of("VERSION_CONFLICT","UNDO_CONFLICT","NOT_FOUND","READ_ONLY_SOURCE","COMMAND_ID_REUSED","FUTURE_MEAL","FUTURE_WORKOUT").contains(failure.getMessage()==null?"":failure.getMessage()))throw new ChatException(failure.getMessage());
            throw failure;
        }
    }
    public ChatToolPlan undoPlan(Long owner,UUID id,ChatToolOperation original){
        var old=ChatJson.read(original.plan().commandJson(),Saved.class);var outcome=ChatJson.read(original.outcomeJson(),ChatActionOutcome.class);
        if(!outcome.undoEligible())throw new ChatException("UNDO_CONFLICT");
        var saved=new Saved(old.epoch(),old.meal()==null?null:new NutritionJournal.Command(id,NutritionJournal.Action.UNDO,null,null,null,null,null,null,outcome.domainOperationId()),old.workout()==null?null:new WorkoutJournal.Command(id,WorkoutJournal.Action.UNDO,null,null,null,null,null,outcome.domainOperationId()));
        return new ChatToolPlan(original.tool(),ChatJson.write(saved),null,null,original.id(),"Отменить запись",outcome.value(),old.restoreDate()==null?outcome.fromDate():old.restoreDate(),null,outcome.timeZone(),null,true).withResource(outcome.resource());
    }
}
