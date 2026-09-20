package com.fit.fitnessapp.ai.domain.conversation;
/** Application-owned reference, never a model-supplied URL. */
public record ChatResourceReference(String kind,Long id) {
    public ChatResourceReference { if(!"QUESTION".equals(kind) || id==null || id<1)throw new IllegalArgumentException("Invalid resource"); }
}
