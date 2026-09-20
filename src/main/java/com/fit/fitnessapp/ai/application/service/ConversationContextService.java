package com.fit.fitnessapp.ai.application.service;
import com.fit.fitnessapp.ai.application.port.out.ConversationRepositoryPort;
import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.knowledge.context.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.util.*;
@Service
public class ConversationContextService {
    private final PersonalAnswerContext context;
    private final ConversationRepositoryPort conversations;
    private final String system;
    private final ChatToolRegistry tools;
    public ConversationContextService(PersonalAnswerContext context,ConversationRepositoryPort conversations,ChatToolRegistry tools)throws java.io.IOException{
        this.context=context;this.conversations=conversations;
        this.tools=tools;
        this.system=new ClassPathResource("prompts/personal-conversation.st").getContentAsString(StandardCharsets.UTF_8);
    }
    public PreparedConversationContext prepare(Long owner,ChatTurn turn){
        var request=new PersonalContextRequest(owner,ContextPurpose.PERSONAL_CHAT,PersonalContextRequest.Scope.valueOf(turn.context().scope()),
                turn.context().fromDate(),turn.context().toDate(),null,false);
        var prepared=context.prepare(request,16000);
        if(!turn.timeZone().equals(prepared.manifest().timeZone()))throw new ChatException("CONTEXT_CHANGED");
        String input=render(turn,prepared,List.of());
        // Reserve space for tool schemas, receipt summaries and the bounded tool loop.
        int promptBudget=32000-Math.max(10000,bytes(ChatJson.write(tools.definitions(turn.effectiveCommand())))+2000);
        int excess=bytes(system)+bytes(input)-promptBudget;
        if(excess>0){
            int budget=16000-excess-128;
            if(budget<256)throw new ChatException("CONTEXT_TOO_LARGE");
            prepared=context.prepare(request,budget);input=render(turn,prepared,List.of());
        }
        if(bytes(system)+bytes(input)>promptBudget)throw new ChatException("CONTEXT_TOO_LARGE");
        var candidates=new ArrayList<>(conversations.history(owner,turn.conversationId(),turn.ordinal(),30));
        var history=new ArrayList<Map<String,Object>>();var ids=new ArrayList<UUID>();int available=0;
        for(var old:candidates){
            if(!old.status().equals("COMPLETED") || old.redacted() || old.answerJson()==null || old.manifestJson()==null)continue;
            available++;
            var manifest=ChatJson.read(old.manifestJson(),PersonalAnswerManifest.class);
            if(!old.context().equals(turn.context()) || !prepared.manifest().fingerprint().equals(manifest.fingerprint()))continue;
            if(history.size()==4)continue;
            var pair=Map.<String,Object>of("question",old.text(),"answer",ChatJson.read(old.answerJson(),ChatAnswer.class));
            history.addFirst(pair);String attempt=render(turn,prepared,history);
            if(bytes(system)+bytes(attempt)>promptBudget){history.removeFirst();continue;}
            ids.addFirst(old.id());input=attempt;
        }
        return new PreparedConversationContext(turn.id(),prepared.manifest(),List.copyOf(ids),system,input,available>ids.size());
    }
    private String render(ChatTurn turn,PersonalAnswerContext.Prepared prepared,List<Map<String,Object>> history){
        return ChatJson.write(Map.of("scope",turn.context(),"timeZone",prepared.manifest().timeZone(),
                "currentMessage",turn.effectiveCommand(),"canonical",prepared.data(),"missingness",prepared.manifest().missingness(),
                "contextOmitted",prepared.manifest().omitted(),"quotedHistory",history));
    }
    private int bytes(String value){return value.getBytes(StandardCharsets.UTF_8).length;}
}
