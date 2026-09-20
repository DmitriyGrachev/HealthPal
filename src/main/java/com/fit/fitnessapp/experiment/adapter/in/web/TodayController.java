package com.fit.fitnessapp.experiment.adapter.in.web;
import com.fit.fitnessapp.auth.CurrentUserApi;
import com.fit.fitnessapp.experiment.application.service.TodayQueryService;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;
@RestController @Profile("local") @RequestMapping("/web-api/today")
public class TodayController {
    private final CurrentUserApi current;private final TodayQueryService today;
    public TodayController(CurrentUserApi current,TodayQueryService today){this.current=current;this.today=today;}
    @GetMapping public TodayQueryService.Today get(){return today.read(current.getCurrentUserId());}
}
