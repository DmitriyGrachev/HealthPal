package com.fit.fitnessapp.ai.domain.conversation;
/** Application-owned reference, never a model-supplied URL. */
public record ChatResourceReference(String kind,Long id,String key,java.time.LocalDate date) {
    public ChatResourceReference(String kind,Long id){this(kind,id,null,null);}
    public ChatResourceReference {
        if("QUESTION".equals(kind)?id==null || id<1 || key!=null || date!=null:
            !java.util.Set.of("MEAL","WORKOUT").contains(kind) || id!=null || date==null || key==null || key.length()>100)
            throw new IllegalArgumentException("Invalid resource");
    }
}
