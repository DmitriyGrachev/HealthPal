package com.fit.fitnessapp.ai.domain.conversation;
import tools.jackson.databind.json.JsonMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
public final class ChatJson {
    public static final JsonMapper MAPPER=JsonMapper.builder().enable(tools.jackson.core.StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
    private ChatJson() {}
    public static String write(Object value) { return MAPPER.writeValueAsString(value); }
    public static <T> T read(String value,Class<T> type) { return MAPPER.readValue(value,type); }
    public static String hash(Object value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(write(value).getBytes(StandardCharsets.UTF_8))); }
        catch(java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
