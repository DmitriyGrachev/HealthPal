package com.fit.fitnessapp.infrastructure.web;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
@Profile("local")
public class AppShellController {
    @GetMapping("/") public String root() { return "redirect:/app/"; }
    @GetMapping({"/app/", "/app/setup", "/app/login", "/app/today", "/app/chat", "/app/me", "/app/settings", "/app/questions", "/app/questions/{id:[0-9]+}", "/app/workouts", "/app/nutrition", "/app/overview"})
    public String shell() { return "forward:/app/index.html"; }
}
