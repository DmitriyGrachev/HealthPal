package com.fit.fitnessapp.ai.application.service;
import com.fit.fitnessapp.ai.application.port.out.ChatToolOperationRepositoryPort;
import com.fit.fitnessapp.ai.domain.conversation.*;
import org.springframework.stereotype.Component;
import java.util.*;
@Component
public class ChatToolRegistry {
    private final List<ChatDomainTools> domains;
    private final ChatToolOperationRepositoryPort operations;
    private final ChatCommandPolicy policy;
    public ChatToolRegistry(List<ChatDomainTools> domains,ChatToolOperationRepositoryPort operations,ChatCommandPolicy policy){this.domains=domains;this.operations=operations;this.policy=policy;}
    public ChatToolContext context(Long owner,PreparedConversationContext prepared,ChatTurn turn){
        var versions=new LinkedHashMap<String,Long>();
        var seed=new ChatToolContext(prepared,Map.of(),operations.recentUndoable(owner,turn.conversationId()),turn.effectiveCommand(),turn.conversationId());
        domains.forEach(domain->domain.captureVersions(owner,seed,versions));
        return new ChatToolContext(prepared,Map.copyOf(versions),seed.undoable(),seed.commandText(),seed.conversationId());
    }
    public List<ChatToolDefinition> definitions(String command){
        var result=new ArrayList<ChatToolDefinition>();
        result.add(ChatToolSchemas.definition("read_personal_context","Read the already prepared personal context for the selected period.",Map.of()));
        if(domains.stream().anyMatch(d->d instanceof JournalChatTools))result.add(ChatToolSchemas.definition("read_journal","Read prepared journals/catalog/connection metadata. MEALS or WORKOUTS also selects that tool group for an explicit write command. Missing is not zero. No external diary content.",Map.of(
            "category",Map.of("type","string","enum",List.of("MEALS","WORKOUTS","FOODS","STATUS")),"date",ChatToolSchemas.string("Optional YYYY-MM-DD inside prepared scope."),"search",ChatToolSchemas.string("Optional literal food name filter; catalog is limited to 50."))));
        if(policy.permitsWrites(command)){
            String text=command.toLowerCase(Locale.ROOT);
            boolean event=!text.matches("(?s).*(?:запомни|режим|расписани|врем[яеи] трениров|вопрос|цель|пересмотр|решени|график).*"),meal=event && text.matches("(?s).*(?:завтрак|обед|ужин|перекус|приём пищи|прием пищи|питани|йогурт|съел|съела|еда|еду|meal|food).*"),workout=event && text.matches("(?s).*(?:трениров|подход|жим|присед|кардио|workout).*" );
            domains.forEach(domain->{if(domain instanceof JournalChatTools){for(var d:domain.definitions())if(meal && d.name().startsWith("meal_") || workout && d.name().startsWith("workout_"))result.add(d);}
                else if(!meal && !workout)result.addAll(domain.definitions());});
        }
        return List.copyOf(result);
    }
    public boolean isRead(String name){return Set.of("read_personal_context","read_journal").contains(name);}
    public Object read(ChatToolProposal proposal,ChatToolContext context){
        if(proposal.name().equals("read_personal_context")){ChatToolSchemas.parse(proposal,Set.of());return "canonical contains the selected personal context";}
        var args=ChatToolSchemas.parse(proposal,Set.of("category","date","search"));
        String category=ChatToolSchemas.text(args,"category"),search=ChatToolSchemas.text(args,"search");var date=ChatToolSchemas.date(args,"date");
        if(category==null || !Set.of("MEALS","WORKOUTS","FOODS","STATUS").contains(category))throw new ChatException("MODEL_TOOL_INVALID");
        var result=new ArrayList<Object>();
        for(var item:JournalChatTools.canonical(context)){
            String kind=item.path("kind").asString();
            if(category.equals("STATUS") && kind.equals("JOURNAL_SCOPE"))result.add(item);
            if(category.equals("FOODS") && kind.equals("FOOD_CATALOG"))result.add(Map.of("alias",item.path("alias").asString(),"limit",50,"foods",item.path("foods").valueStream().filter(f->search==null || f.path("spec").path("name").asString().toLowerCase(Locale.ROOT).contains(search.toLowerCase(Locale.ROOT))).toList()));
            if(Set.of("MEALS","WORKOUTS").contains(category) && kind.equals("JOURNAL_DAY") && (date==null || date.toString().equals(item.path("date").asString())))
                result.add(Map.of("alias",item.path("alias").asString(),"date",item.path("date"),"data",item.path(category.equals("MEALS")?"nutrition":"workouts")));
        }
        var value=Map.of("items",result,"onlyPreparedScope",true,"noResultMeansMissing",true);
        if(ChatJson.write(value).getBytes(java.nio.charset.StandardCharsets.UTF_8).length<=900)return value;
        var aliases=result.stream().map(item->ChatJson.MAPPER.valueToTree(item).path("alias").asString()).distinct().toList();
        return Map.of("sourceAliases",aliases,"category",category,"note","Use details already present in canonical; results are bounded to prepared scope. Search filters food names only.");
    }
    public List<ChatToolDefinition> afterRead(ChatToolProposal proposal,List<ChatToolDefinition> previous,String command){
        if(!proposal.name().equals("read_journal") || !policy.permitsWrites(command))return previous;
        String category=ChatToolSchemas.text(ChatToolSchemas.parse(proposal,Set.of("category","date","search")),"category");
        if(!Set.of("MEALS","WORKOUTS").contains(category))return previous;
        var result=new ArrayList<ChatToolDefinition>(previous.stream().filter(d->isRead(d.name())).toList());
        domains.stream().filter(d->d instanceof JournalChatTools).flatMap(d->d.definitions().stream()).filter(d->d.name().startsWith(category.equals("MEALS")?"meal_":"workout_")).forEach(result::add);
        return List.copyOf(result);
    }
    public ChatToolPlan normalize(Long owner,UUID id,ChatToolProposal proposal,ChatToolContext context){return domain(proposal.name()).normalize(owner,id,proposal,context);}
    public ChatActionOutcome execute(Long owner,ChatToolPlan plan){return domain(plan.tool()).execute(owner,plan);}
    public ChatToolPlan undoPlan(Long owner,UUID id,ChatToolOperation original){return domain(original.tool()).undoPlan(owner,id,original);}
    private ChatDomainTools domain(String tool){
        return domains.stream().filter(d->d.definitions().stream().anyMatch(def->def.name().equals(tool))).findFirst().orElseThrow(()->new ChatException("TOOL_NOT_ALLOWED"));
    }
}
