package com.fit.fitnessapp.nutrition.adapter.out.api;
import com.fit.fitnessapp.nutrition.ExternalNutrition;
import com.fit.fitnessapp.nutrition.FoodSpec;
import com.fit.fitnessapp.nutrition.domain.NutritionJournalFailure;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
public final class FatSecretLiveJson {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    public static List<ExternalNutrition.Entry> day(String body, LocalDate date) {
        try {
            List<ExternalNutrition.Entry> result = new ArrayList<>(); Set<String> seen = new HashSet<>();
            for (var row : rows(body, "food_entries", "food_entry", 1000)) {
                String id = text(row, "food_entry_id", true, 19);
                if (!id.matches("[1-9][0-9]{0,18}") || !seen.add(id) || !date.equals(date(row))) invalid();
                result.add(new ExternalNutrition.Entry(id, text(row, "food_entry_name", true, 1000),
                        text(row, "food_entry_description", false, 2000), text(row, "meal", false, 100), macros(row)));
            }
            return List.copyOf(result);
        } catch (NutritionJournalFailure ex) { throw ex; }
        catch (RuntimeException ex) { throw new NutritionJournalFailure("FATSECRET_RESPONSE_INVALID"); }
    }
    public static List<ExternalNutrition.MonthDay> month(String body, YearMonth month) {
        try {
            List<ExternalNutrition.MonthDay> result = new ArrayList<>(); Set<LocalDate> seen = new HashSet<>();
            for (var row : rows(body, "month", "day", 31)) {
                var date = date(row);
                if (!month.equals(YearMonth.from(date)) || !seen.add(date)) invalid();
                result.add(new ExternalNutrition.MonthDay(date, macros(row)));
            }
            result.sort(Comparator.comparing(ExternalNutrition.MonthDay::date)); return List.copyOf(result);
        } catch (NutritionJournalFailure ex) { throw ex; }
        catch (RuntimeException ex) { throw new NutritionJournalFailure("FATSECRET_RESPONSE_INVALID"); }
    }
    private static List<JsonNode> rows(String body, String container, String name, int limit) {
        if (body == null || body.getBytes(StandardCharsets.UTF_8).length > 1_048_576) invalid();
        var root = JSON.readTree(body);
        if (root == null || !root.isObject()) invalid();
        if (root.has("error")) throw new NutritionJournalFailure(root.path("error").path("code").asString().equals("9") ? "FATSECRET_AUTH_REQUIRED" : "FATSECRET_UNAVAILABLE");
        if (!root.has(container)) invalid();
        var group = root.get(container);
        if (group.isNull() || group.isString() && group.asString().isEmpty()) return List.of();
        if (!group.isObject()) invalid();
        var rows = group.get(name);
        if (rows == null) {
            // Month envelopes may include just the explicit date bounds when empty.
            if (group.isEmpty() || container.equals("month") && group.has("from_date_int") && group.has("to_date_int")) return List.of();
            invalid();
        }
        if (rows.isNull()) return List.of();
        if (rows.isObject()) return List.of(rows);
        if (!rows.isArray() || rows.size() > limit) invalid();
        List<JsonNode> result = new ArrayList<>(); rows.forEach(row -> { if (!row.isObject()) invalid(); result.add(row); }); return result;
    }
    private static LocalDate date(JsonNode row) { return LocalDate.ofEpochDay(Long.parseLong(text(row, "date_int", true, 10))); }
    private static String text(JsonNode row, String field, boolean required, int max) {
        var value = row.get(field);
        if (value == null || value.isNull()) { if (required) invalid(); return null; }
        if (!value.isString() && !value.isNumber()) invalid();
        String text = value.asString(); if (text.length() > max || required && text.isBlank()) invalid(); return text;
    }
    private static BigDecimal number(JsonNode row, String field) {
        String value = text(row, field, false, 32); if (value == null) return null;
        if (!value.matches("[0-9]+(?:\\.[0-9]{1,9})?")) invalid();
        var number = new BigDecimal(value); if (number.compareTo(new BigDecimal("1000000000")) > 0) invalid(); return number;
    }
    private static FoodSpec.Macros macros(JsonNode row) { return new FoodSpec.Macros(number(row,"calories"), number(row,"protein"), number(row,"fat"), number(row,"carbohydrate")); }
    private static void invalid() { throw new NutritionJournalFailure("FATSECRET_RESPONSE_INVALID"); }
    private FatSecretLiveJson() {}
}
