package com.fit.fitnessapp.ai.application.service;

import org.springframework.stereotype.Component;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.regex.Pattern;

@Component
public class ChatCommandPolicy {
    private static final Pattern COMMAND = Pattern.compile("^(?:пожалуйста[, :]*\\s*)?(?:запиши|добавь|удали|повтори|запомни|сохрани|измени|исправь|заверши|отмени|выбери|замени|назначь|перенеси|верни|закрой|remember|save|change|correct|undo|record|add|delete|repeat)\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern DATE = Pattern.compile("(?<!\\d)(\\d{4}-\\d{2}-\\d{2})(?!\\d)");
    public boolean permitsWrites(String text) {
        String value = text == null ? "" : text.strip().toLowerCase(Locale.ROOT);
        return !value.contains("?") && !value.matches("(?Us).*\\b(?:может|возможно|если|например)\\b.*") && COMMAND.matcher(value).find();
    }
    public String decide(String text,String tool,String value,LocalDate date,String scope,int count,boolean missing) {
        if (!permitsWrites(text)) return "DISCUSSION";
        if (missing) return "CLARIFY";
        if (count != 1 || !"NOW".equals(scope) || !Set.of("personal_create","personal_change","personal_retire").contains(tool)) return "PREVIEW";
        if (value != null && !text.toLowerCase(Locale.ROOT).contains(value.toLowerCase(Locale.ROOT))) return "PREVIEW";
        if (date == null) return "CLARIFY";
        return "AUTO";
    }
    public LocalDate dateIn(String text,LocalDate today) {
        String value = text.toLowerCase(Locale.ROOT);
        var matcher = DATE.matcher(value);
        if (matcher.find()) {
            try { return LocalDate.parse(matcher.group(1)); } catch (DateTimeException invalid) { return null; }
        }
        if (word(value,"послезавтра")) return today.plusDays(2);
        if (word(value,"завтра")) return today.plusDays(1);
        if (word(value,"сегодня")) return today;
        if (word(value,"позавчера")) return today.minusDays(2);
        if (word(value,"вчера")) return today.minusDays(1);
        String[] weekdays = {"понедельника","вторника","среды","четверга","пятницы","субботы","воскресенья"};
        for (int i=0;i<weekdays.length;i++) if (value.contains("с "+weekdays[i]) || value.contains("со "+weekdays[i]))
            return today.with(TemporalAdjusters.next(DayOfWeek.of(i+1)));
        return null;
    }
    private static boolean word(String value,String word){return Pattern.compile("\\b"+word+"\\b",Pattern.UNICODE_CHARACTER_CLASS).matcher(value).find();}
}
