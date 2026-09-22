package com.fit.fitnessapp.knowledge.context;
import java.util.*;
/** Optional owner-scoped context. Implementations must never fetch restricted provider content. */
public interface PersonalAnswerContributor {
    record Item(String kind, long id, long version, Map<String,Object> data) {}
    List<Item> items(PersonalContextRequest request, String timeZone);
    boolean supports(String kind);
    Item current(Long owner, PersonalAnswerManifest manifest, PersonalAnswerManifest.Source source);
}
