package com.fit.fitnessapp.workout.domain;

import org.apache.commons.codec.digest.DigestUtils;
import tools.jackson.databind.json.JsonMapper;

public final class WorkoutJournalJson {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private WorkoutJournalJson() {}
    public static String write(Object value) { return JSON.writeValueAsString(value); }
    public static <T> T read(String text, Class<T> type) { return JSON.readValue(text, type); }
    public static String hash(Object value) { return DigestUtils.sha256Hex(write(value)); }
}
