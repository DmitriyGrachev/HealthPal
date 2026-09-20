package com.fit.fitnessapp.ai.domain.conversation;
import java.util.List;
public record ChatAnswer(List<Block> blocks,List<String> usedSourceAliases) {
    public record Block(String kind,String text,List<String> sourceAliases) {}
}
