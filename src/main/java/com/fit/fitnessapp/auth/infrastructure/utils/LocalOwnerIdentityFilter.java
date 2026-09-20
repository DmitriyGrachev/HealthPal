package com.fit.fitnessapp.auth.infrastructure.utils;

import com.fit.fitnessapp.auth.application.service.LocalOwnerBootstrapService;
import com.fit.fitnessapp.auth.application.service.UserDetailsService;
import com.fit.fitnessapp.auth.domain.AuthenticatedUserPrincipal;
import com.fit.fitnessapp.exception.ApiErrorResponseWriter;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;

/** Installed inside security chains only; never registered as a servlet filter. */
public class LocalOwnerIdentityFilter extends OncePerRequestFilter {
    private final LocalOwnerBootstrapService owners;
    private final UserDetailsService users;
    private final ApiErrorResponseWriter errors;
    public LocalOwnerIdentityFilter(LocalOwnerBootstrapService owners, UserDetailsService users, ApiErrorResponseWriter errors) {
        this.owners = owners; this.users = users; this.errors = errors;
    }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AuthenticatedUserPrincipal principal) {
            try {
                users.loadPrincipalByIdentity(principal.userId(), principal.lifecycleEpoch());
                if (!owners.isOwner(principal.userId())) {
                    reject(request, response, request.getRequestURI().startsWith("/web-api/") ? HttpStatus.UNAUTHORIZED : HttpStatus.FORBIDDEN,
                            request.getRequestURI().startsWith("/web-api/") ? "UNAUTHORIZED" : "LOCAL_OWNER_ONLY");
                    return;
                }
            } catch (AuthenticationException ex) {
                reject(request, response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED"); return;
            } catch (DataAccessException ex) {
                errors.write(request, response, HttpStatus.SERVICE_UNAVAILABLE, "LOCAL_STORAGE_UNAVAILABLE", "Local storage is unavailable"); return;
            }
        }
        chain.doFilter(request, response);
    }
    private void reject(HttpServletRequest request, HttpServletResponse response, HttpStatus status, String code) throws IOException {
        SecurityContextHolder.clearContext();
        var session = request.getSession(false);
        if (session != null) session.invalidate();
        errors.write(request, response, status, code, "Owner authentication required");
    }
}
