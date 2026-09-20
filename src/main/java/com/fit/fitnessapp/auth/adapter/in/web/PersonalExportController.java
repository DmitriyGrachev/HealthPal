package com.fit.fitnessapp.auth.adapter.in.web;

import com.fit.fitnessapp.auth.CurrentUserApi;
import com.fit.fitnessapp.auth.application.port.in.UserDataExportManifestUseCase;
import com.fit.fitnessapp.auth.domain.UserDataExportManifest;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController @Profile("local")
@RequestMapping("/web-api/export")
public class PersonalExportController {
    private final CurrentUserApi currentUser;
    private final UserDataExportManifestUseCase exports;
    public PersonalExportController(CurrentUserApi currentUser, UserDataExportManifestUseCase exports) {
        this.currentUser=currentUser; this.exports=exports;
    }
    @GetMapping
    public ResponseEntity<UserDataExportManifest> download() {
        var manifest=exports.exportUserData(currentUser.getCurrentUserId());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("healthpal-export-v2.json").build().toString())
            .body(manifest);
    }
}
