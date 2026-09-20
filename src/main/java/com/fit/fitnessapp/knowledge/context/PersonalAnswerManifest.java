package com.fit.fitnessapp.knowledge.context;
import java.time.*;
import java.util.*;
public record PersonalAnswerManifest(String scope,LocalDate fromDate,LocalDate toDate,String timeZone,UUID ownerEpoch,
        int policyVersion,int byteBudget,String fingerprint,List<Source> sources,List<String> missingness,
        Instant nextBoundary,boolean omitted) {
    public record Source(String alias,String kind,UUID entryId,UUID segmentId,Long id,long sourceVersion,
            long version,String contentHash,String projectionHash) {}
}
