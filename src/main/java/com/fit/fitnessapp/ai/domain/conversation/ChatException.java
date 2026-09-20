package com.fit.fitnessapp.ai.domain.conversation;
public class ChatException extends RuntimeException {
    private final String code;
    public ChatException(String code) { super(code); this.code=code; }
    public String code() { return code; }
}
