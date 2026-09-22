package com.fit.fitnessapp.routines.application.port.out;
import com.fit.fitnessapp.routines.JournalShortcuts.*;
import java.util.*;
public interface ShortcutsRepository {
    record Saved(String fingerprint,Receipt receipt) {}
    boolean lock(Long owner,UUID epoch);
    List<Template> templates(Long owner);
    Optional<Template> template(Long owner,UUID id);
    void save(Long owner,Template template);
    void delete(Long owner,UUID id);
    List<UUID> favorites(Long owner);
    void favorite(Long owner,UUID food,boolean selected);
    Optional<Saved> prior(Long owner,UUID command);
    void record(Long owner,String fingerprint,Receipt receipt);
}
