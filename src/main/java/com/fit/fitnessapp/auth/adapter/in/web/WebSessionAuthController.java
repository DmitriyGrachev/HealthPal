package com.fit.fitnessapp.auth.adapter.in.web;

import com.fit.fitnessapp.auth.application.service.LocalOwnerBootstrapService;
import com.fit.fitnessapp.auth.domain.*;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.*;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@Profile("local")
@RequestMapping("/web-api/auth")
public class WebSessionAuthController {
    private final LocalOwnerBootstrapService owners;
    private final HttpSessionSecurityContextRepository contexts;
    private final HttpSessionCsrfTokenRepository csrf;
    public WebSessionAuthController(LocalOwnerBootstrapService owners, HttpSessionSecurityContextRepository contexts, HttpSessionCsrfTokenRepository csrf) {
        this.owners = owners; this.contexts = contexts; this.csrf = csrf;
    }
    public record SetupRequest(@NotNull LocalSetupStatus.Mode mode, @NotBlank @Size(max=64) String username,
            @NotBlank @Size(max=128) String password, String email, String timeZone) {
        @JsonAnySetter public void unknown(String name, Object value) { throw new IllegalArgumentException("Unknown setup field"); }
    }
    public record Login(@NotBlank @Size(max=64) String username, @NotBlank @Size(max=128) String password) {}
    public record Owner(Long id, String username, java.util.UUID lifecycleEpoch) {}
    public record SessionView(boolean authenticated, Owner owner, int idleTimeoutSeconds) {
        static SessionView of(AuthenticatedUserPrincipal user) { return new SessionView(true, new Owner(user.userId(), user.username(), user.lifecycleEpoch()), 28800); }
    }
    @GetMapping("/setup-status") public LocalSetupStatus status() { return owners.status(); }
    @GetMapping("/csrf") public Map<String, String> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName(), "token", token.getToken());
    }
    @PostMapping("/setup")
    public ResponseEntity<SessionView> setup(@Valid @RequestBody SetupRequest body, HttpServletRequest request, HttpServletResponse response) {
        // The transactional service has committed before any authentication is saved in the session.
        var principal = owners.setup(body.mode(), body.username(), body.password(), body.email(), body.timeZone());
        establishSession(principal, request, response);
        return ResponseEntity.status(body.mode() == LocalSetupStatus.Mode.CREATE ? HttpStatus.CREATED : HttpStatus.OK).body(SessionView.of(principal));
    }
    @PostMapping("/login") public SessionView login(@Valid @RequestBody Login body, HttpServletRequest request, HttpServletResponse response) {
        var principal = owners.login(body.username(), body.password());
        establishSession(principal, request, response);
        return SessionView.of(principal);
    }
    @GetMapping("/session") public SessionView session(@AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        return SessionView.of(principal);
    }
    @PostMapping("/logout") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request, HttpServletResponse response) {
        SecurityContextHolder.clearContext();
        csrf.saveToken(null, request, response);
        var session = request.getSession(false);
        if (session != null) session.invalidate();
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from("HPSESSION", "").path("/web-api")
                .httpOnly(true).secure(request.isSecure()).sameSite("Lax").maxAge(0).build().toString());
    }
    private void establishSession(AuthenticatedUserPrincipal principal, HttpServletRequest request, HttpServletResponse response) {
        request.getSession(true);
        request.changeSessionId();
        request.getSession().setMaxInactiveInterval(28800);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        csrf.saveToken(null, request, response);
    }
}
