package com.fit.fitnessapp.ai.application.service;
import com.fit.fitnessapp.ai.domain.conversation.*;
import tools.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.util.*;
final class ChatToolSchemas {
    private ChatToolSchemas() {}
    static ChatToolDefinition definition(String name,String description,Map<String,Object> fields) {
        return new ChatToolDefinition(name,description,ChatJson.write(Map.of("type","object","properties",fields,"additionalProperties",false)));
    }
    static Map<String,Object> string(String description) { return Map.of("type","string","description",description); }
    static JsonNode parse(ChatToolProposal proposal,Set<String> allowed) {
        if(proposal.arguments()==null || proposal.arguments().length()>12000)throw new ChatException("MODEL_TOOL_INVALID");
        try {
            var node=ChatJson.MAPPER.readTree(proposal.arguments());
            if(!node.isObject() || !allowed.containsAll(node.propertyNames()))throw new ChatException("MODEL_TOOL_INVALID");
            return node;
        } catch(RuntimeException invalid) { throw new ChatException("MODEL_TOOL_INVALID"); }
    }
    static String text(JsonNode node,String field) {
        var value=node.get(field);if(value==null || value.isNull())return null;
        if(!value.isString() || value.asString().length()>2000)throw new ChatException("MODEL_TOOL_INVALID");
        return value.asString().strip();
    }
    static LocalDate date(JsonNode node,String field) {
        var value=text(node,field);try{return value==null?null:LocalDate.parse(value);}catch(RuntimeException invalid){throw new ChatException("MODEL_TOOL_INVALID");}
    }
    static UUID uuid(JsonNode node,String field) {
        var value=text(node,field);try{return value==null?null:UUID.fromString(value);}catch(RuntimeException invalid){throw new ChatException("MODEL_TOOL_INVALID");}
    }
}
