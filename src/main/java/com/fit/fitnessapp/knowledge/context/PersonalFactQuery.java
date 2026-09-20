package com.fit.fitnessapp.knowledge.context;
import java.util.*;
public interface PersonalFactQuery {
    record Target(UUID id,String key,long version,List<PersonalFactView> segments) {}
    Target target(Long owner,UUID id);
}
