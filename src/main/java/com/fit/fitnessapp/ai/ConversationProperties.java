package com.fit.fitnessapp.ai;
import org.springframework.boot.context.properties.ConfigurationProperties;
@ConfigurationProperties("app.chat")
public record ConversationProperties(boolean enabled,String provider,String model,String apiKey) {
    public ConversationProperties { provider=provider==null?"openrouter":provider; model=model==null?"":model.strip();apiKey=apiKey==null?"":apiKey.strip(); }
    public boolean configured(){return "openrouter".equals(provider) && !model.isBlank() && !apiKey.isBlank();}
    @Override public String toString(){return "ConversationProperties[enabled="+enabled+", provider="+provider+", key=REDACTED]";}
}
