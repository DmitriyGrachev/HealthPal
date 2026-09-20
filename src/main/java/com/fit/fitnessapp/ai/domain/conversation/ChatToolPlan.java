package com.fit.fitnessapp.ai.domain.conversation;
import java.time.LocalDate;
import java.util.UUID;
import java.util.List;
/** Normalized by the application; model output never supplies the command ID or owner. */
public record ChatToolPlan(String tool,String commandJson,UUID targetEntryId,Long targetGoalId,UUID undoOf,
        String label,String value,LocalDate fromDate,LocalDate untilDateExclusive,String timeZone,String clarification,boolean forcePreview,List<String> details,ChatResourceReference resource) {
    public ChatToolPlan { details=details==null?List.of():List.copyOf(details); }
    public ChatToolPlan(String tool,String commandJson,UUID targetEntryId,Long targetGoalId,UUID undoOf,String label,String value,
            LocalDate fromDate,LocalDate untilDateExclusive,String timeZone,String clarification,boolean forcePreview) {
        this(tool,commandJson,targetEntryId,targetGoalId,undoOf,label,value,fromDate,untilDateExclusive,timeZone,clarification,forcePreview,List.of(),null);
    }
    public ChatToolPlan withDetails(List<String> values){return new ChatToolPlan(tool,commandJson,targetEntryId,targetGoalId,undoOf,label,value,fromDate,untilDateExclusive,timeZone,clarification,forcePreview,values,resource);}
    public ChatToolPlan withResource(ChatResourceReference ref){return new ChatToolPlan(tool,commandJson,targetEntryId,targetGoalId,undoOf,label,value,fromDate,untilDateExclusive,timeZone,clarification,forcePreview,details,ref);}
}
