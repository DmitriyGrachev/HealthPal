package com.fit.fitnessapp.nutrition.domain;
import org.apache.commons.codec.digest.DigestUtils;
import tools.jackson.databind.json.JsonMapper;
public final class NutritionJournalJson {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private NutritionJournalJson() {}
    public static String write(Object value) { return JSON.writeValueAsString(value); }
    public static <T> T read(String value, Class<T> type) { return JSON.readValue(value, type); }
    public static String hash(Object value) { return DigestUtils.sha256Hex(write(value)); }
}
