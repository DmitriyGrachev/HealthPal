package com.fit.fitnessapp.nutrition.adapter.in.web;

import com.fit.fitnessapp.auth.CurrentUserApi;
import com.fit.fitnessapp.nutrition.ExternalNutrition;
import com.fit.fitnessapp.nutrition.application.service.LocalFatSecretService;
import com.fit.fitnessapp.nutrition.domain.NutritionJournalFailure;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.time.*;
import java.util.Map;

@RestController @Profile("local") @RequestMapping("/web-api/nutrition/fatsecret")
public class LocalFatSecretController {
    private final LocalFatSecretService service; private final CurrentUserApi current;
    public LocalFatSecretController(LocalFatSecretService service,CurrentUserApi current){this.service=service;this.current=current;}
    private <T> ResponseEntity<T> fresh(T value){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);}
    @GetMapping("/status") public ResponseEntity<ExternalNutrition.Status> status(){return fresh(service.status(current.getCurrentUserId()));}
    @PostMapping("/connect") public ResponseEntity<Map<String,String>> connect(HttpServletRequest request){
        var identity=current.getCurrentIdentity();return fresh(Map.of("url",service.connect(identity.userId(),identity.lifecycleEpoch(),request.getSession().getId())));
    }
    @GetMapping("/callback") public ResponseEntity<Void> callback(HttpServletRequest request,@RequestParam("oauth_token") String token,@RequestParam(value="oauth_verifier",required=false) String verifier){
        var identity=current.getCurrentIdentity();String result="connected";
        try{service.callback(identity.userId(),identity.lifecycleEpoch(),request.getSession().getId(),token,verifier);}
        catch(NutritionJournalFailure ex){result="failed";}
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(URI.create("/app/nutrition?fatsecret="+result))
                .cacheControl(CacheControl.noStore()).header("Referrer-Policy","no-referrer").build();
    }
    @PostMapping("/disconnect") public ResponseEntity<ExternalNutrition.Status> disconnect(){var identity=current.getCurrentIdentity();service.disconnect(identity.userId(),identity.lifecycleEpoch());return fresh(service.status(identity.userId()));}
    @GetMapping("/day") public ResponseEntity<ExternalNutrition.DayView> day(@RequestParam LocalDate date){return fresh(service.day(current.getCurrentUserId(),date));}
    @GetMapping("/month") public ResponseEntity<ExternalNutrition.MonthView> month(@RequestParam YearMonth month){return fresh(service.month(current.getCurrentUserId(),month));}
    @PostMapping("/selection") public ResponseEntity<ExternalNutrition.DayView> select(@RequestBody ExternalNutrition.Selection selection){var identity=current.getCurrentIdentity();return fresh(service.select(identity.userId(),identity.lifecycleEpoch(),selection));}
}
