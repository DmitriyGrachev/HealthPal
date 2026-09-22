package com.fit.fitnessapp.routines.adapter.in;
import com.fit.fitnessapp.routines.JournalShortcuts;
import com.fit.fitnessapp.auth.CurrentUserApi;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController @Profile("local") @RequestMapping("/web-api/routines")
public class JournalShortcutsController {
    private final JournalShortcuts shortcuts;private final CurrentUserApi current;
    public JournalShortcutsController(JournalShortcuts shortcuts,CurrentUserApi current){this.shortcuts=shortcuts;this.current=current;}
    @GetMapping("/templates") public List<JournalShortcuts.Template> templates(){return shortcuts.templates(current.getCurrentUserId());}
    @GetMapping("/templates/{id}/draft") public JournalShortcuts.Draft draft(@PathVariable UUID id){return shortcuts.draft(current.getCurrentUserId(),id);}
    @GetMapping("/foods") public List<JournalShortcuts.Food> foods(){return shortcuts.foods(current.getCurrentUserId());}
    @GetMapping("/recent") public JournalShortcuts.Recent recent(){return shortcuts.recent(current.getCurrentUserId());}
    @PostMapping("/commands") public JournalShortcuts.Receipt command(@RequestBody JournalShortcuts.Command command){var identity=current.getCurrentIdentity();return shortcuts.execute(identity.userId(),identity.lifecycleEpoch(),command);}
    @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<?> invalid(IllegalArgumentException failure){
        String code=Set.of("NOT_FOUND","VERSION_CONFLICT","COMMAND_ID_REUSED","SHORTCUT_LIMIT").contains(String.valueOf(failure.getMessage()))?failure.getMessage():"INVALID_TEMPLATE";
        return ResponseEntity.status(code.equals("NOT_FOUND")?404:code.equals("VERSION_CONFLICT") || code.equals("COMMAND_ID_REUSED")?409:400).cacheControl(CacheControl.noStore()).body(Map.of("code",code,"message",code));
    }
}
