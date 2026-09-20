package com.fit.fitnessapp.ai.adapter.in.web;
import com.fit.fitnessapp.ai.application.port.in.ConversationUseCase;
import com.fit.fitnessapp.ai.application.service.ConversationPresentationService;
import com.fit.fitnessapp.ai.application.service.ChatToolOperationService;
import com.fit.fitnessapp.ai.application.service.ConversationPresentationService.TurnView;
import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.auth.domain.AuthenticatedUserPrincipal;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
@RestController @Profile("local") @RequestMapping("/web-api/conversations")
public class ConversationController {
    private final ConversationUseCase conversations;
    private final ConversationPresentationService presentation;
    private final ChatToolOperationService tools;
    public ConversationController(ConversationUseCase conversations,ConversationPresentationService presentation,ChatToolOperationService tools){this.conversations=conversations;this.presentation=presentation;this.tools=tools;}
    public record Create(UUID id){@JsonAnySetter public void unknown(String name,Object value){throw new ChatException("INVALID_REQUEST");}}
    public record Archive(Boolean archived){@JsonAnySetter public void unknown(String name,Object value){throw new ChatException("INVALID_REQUEST");}}
    public record Submit(UUID clientRequestId,String text,ChatContextScope context){@JsonAnySetter public void unknown(String name,Object value){throw new ChatException("INVALID_REQUEST");}}
    public record Continue(UUID clientRequestId,int expectedRevision,String kind,String text){@JsonAnySetter public void unknown(String name,Object value){throw new ChatException("INVALID_REQUEST");}}
    public record Undo(UUID clientRequestId){@JsonAnySetter public void unknown(String name,Object value){throw new ChatException("INVALID_REQUEST");}}
    public record Cursor(Instant createdAt,UUID id){}
    public record Page(List<Conversation> items,String nextCursor){}
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public Conversation create(@AuthenticationPrincipal AuthenticatedUserPrincipal p,@RequestBody Create request){return conversations.create(p.userId(),p.lifecycleEpoch(),request.id());}
    @GetMapping public Page list(@AuthenticationPrincipal AuthenticatedUserPrincipal p,@RequestParam(defaultValue="false")boolean archived,
            @RequestParam(required=false)String cursor,@RequestParam(defaultValue="20")int limit){
        Cursor before=null;
        if(cursor!=null)try{
            if(cursor.length()>512)throw new IllegalArgumentException();
            before=ChatJson.read(new String(Base64.getUrlDecoder().decode(cursor),StandardCharsets.UTF_8),Cursor.class);
        }catch(RuntimeException e){throw new ChatException("INVALID_CURSOR");}
        var rows=conversations.list(p.userId(),p.lifecycleEpoch(),archived,before==null?null:before.createdAt(),before==null?null:before.id(),limit);
        String next=null;if(rows.size()==Math.max(1,Math.min(50,limit))) {
            var last=rows.getLast();next=Base64.getUrlEncoder().withoutPadding().encodeToString(ChatJson.write(new Cursor(last.createdAt(),last.id())).getBytes(StandardCharsets.UTF_8));
        }
        return new Page(rows,next);
    }
    @PatchMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archive(@AuthenticationPrincipal AuthenticatedUserPrincipal p,@PathVariable UUID id,@RequestBody Archive request){
        if(request.archived()==null)throw new ChatException("INVALID_REQUEST");conversations.archive(p.userId(),p.lifecycleEpoch(),id,request.archived());
    }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUserPrincipal p,@PathVariable UUID id){conversations.delete(p.userId(),p.lifecycleEpoch(),id);}
    @GetMapping("/{id}/turns") public List<TurnView> history(@AuthenticationPrincipal AuthenticatedUserPrincipal p,@PathVariable UUID id,
            @RequestParam(required=false)Long beforeOrdinal,@RequestParam(defaultValue="30")int limit){
        return presentation.present(p.userId(),conversations.history(p.userId(),p.lifecycleEpoch(),id,beforeOrdinal,limit));
    }
    @PostMapping("/{id}/turns") @ResponseStatus(HttpStatus.ACCEPTED)
    public TurnView submit(@AuthenticationPrincipal AuthenticatedUserPrincipal p,@PathVariable UUID id,@RequestBody Submit request){
        return view(p,conversations.submit(p.userId(),p.lifecycleEpoch(),id,new ConversationUseCase.Submission(request.clientRequestId(),request.text(),request.context())));
    }
    @GetMapping("/{id}/turns/by-request/{request}") public TurnView byRequest(@AuthenticationPrincipal AuthenticatedUserPrincipal p,@PathVariable UUID id,@PathVariable UUID request){
        return view(p,conversations.findByRequest(p.userId(),p.lifecycleEpoch(),id,request).orElseThrow(()->new ChatException("NOT_FOUND")));
    }
    @GetMapping("/{id}/turns/{turn}") public TurnView get(@AuthenticationPrincipal AuthenticatedUserPrincipal p,@PathVariable UUID id,@PathVariable UUID turn){
        return view(p,conversations.get(p.userId(),p.lifecycleEpoch(),id,turn));
    }
    @PostMapping("/{id}/turns/{turn}/cancel") public TurnView cancel(@AuthenticationPrincipal AuthenticatedUserPrincipal p,@PathVariable UUID id,@PathVariable UUID turn){
        return view(p,conversations.cancel(p.userId(),p.lifecycleEpoch(),id,turn));
    }
    @GetMapping("/{id}/turns/{turn}/sources/{alias}") public Object source(@AuthenticationPrincipal AuthenticatedUserPrincipal p,
            @PathVariable UUID id,@PathVariable UUID turn,@PathVariable String alias){
        return presentation.source(p.userId(),conversations.get(p.userId(),p.lifecycleEpoch(),id,turn),alias);
    }
    @PostMapping("/{id}/turns/{turn}/continue") @ResponseStatus(HttpStatus.ACCEPTED)
    public TurnView resume(@AuthenticationPrincipal AuthenticatedUserPrincipal p,@PathVariable UUID id,@PathVariable UUID turn,@RequestBody Continue request){
        return view(p,tools.continueTurn(p.userId(),p.lifecycleEpoch(),id,turn,new ChatToolOperationService.Continuation(request.clientRequestId(),request.expectedRevision(),request.kind(),request.text())));
    }
    @PostMapping("/{id}/operations/{operation}/undo")
    public TurnView undo(@AuthenticationPrincipal AuthenticatedUserPrincipal p,@PathVariable UUID id,@PathVariable UUID operation,@RequestBody Undo request){
        var result=tools.undo(p.userId(),p.lifecycleEpoch(),id,operation,request.clientRequestId());
        return view(p,conversations.get(p.userId(),p.lifecycleEpoch(),id,result.turnId()));
    }
    private TurnView view(AuthenticatedUserPrincipal p,ChatTurn turn){return presentation.present(p.userId(),List.of(turn)).getFirst();}
}
