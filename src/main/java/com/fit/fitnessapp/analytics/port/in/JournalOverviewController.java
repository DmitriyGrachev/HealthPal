package com.fit.fitnessapp.analytics.port.in;
import com.fit.fitnessapp.api.journal.JournalOverviewQuery;
import com.fit.fitnessapp.auth.CurrentUserApi;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import java.time.LocalDate;
import java.util.Map;
@RestController @Profile("local") @RequestMapping("/web-api/overview")
public class JournalOverviewController {
    private final JournalOverviewQuery overview;private final CurrentUserApi current;
    public JournalOverviewController(JournalOverviewQuery overview,CurrentUserApi current){this.overview=overview;this.current=current;}
    @GetMapping public ResponseEntity<JournalOverviewQuery.Snapshot> read(@RequestParam LocalDate fromDate,@RequestParam LocalDate toDate){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(overview.read(current.getCurrentUserId(),fromDate,toDate));}
    @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<?> invalid(){return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(Map.of("code","INVALID_OVERVIEW_PERIOD","message","Выбери от 1 до 31 прошедшего дня."));}
}
