package com.fit.fitnessapp.experiment.application.service;
import tools.jackson.databind.json.JsonMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
public final class QuestionJson {
    private static final JsonMapper JSON=JsonMapper.builder().build();
    private QuestionJson(){}
    public static String write(Object value){return JSON.writeValueAsString(value);}
    public static <T> T read(String text,Class<T> type){return JSON.readValue(text,type);}
    public static String hash(Object value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(write(value).getBytes(StandardCharsets.UTF_8)));}
        catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}}
}
