package com.fit.fitnessapp.auth.infrastructure.utils;

import com.fit.fitnessapp.auth.infrastructure.config.SecurityProperties;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import java.util.Date;
import javax.crypto.SecretKey;

@Service
public class JwtCore {

    private final SecurityProperties securityProperties;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public JwtCore(SecurityProperties securityProperties, ObjectProvider<Clock> clockProvider) {
        this.securityProperties = securityProperties;
        this.clock = clockProvider.getIfAvailable(Clock::systemUTC);
    }

    public JwtCore(SecurityProperties securityProperties) {
        this.securityProperties = securityProperties;
        this.clock = Clock.systemUTC();
    }

    private SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(Decoders.BASE64.decode(securityProperties.secret()));
    }

    public String generateToken(com.fit.fitnessapp.auth.domain.AuthenticatedUserPrincipal userDetails) {
        Instant issuedAt = clock.instant();
        return Jwts.builder()
                .subject(userDetails.userId().toString())
                .claim("epoch", userDetails.lifecycleEpoch().toString())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(issuedAt.plus(securityProperties.jwtExpiration())))
                .signWith(getSigningKey())
                .compact();
    }

    public record TokenIdentity(Long userId, java.util.UUID lifecycleEpoch) {}

    public TokenIdentity getIdentityFromJwt(String token) {
        var claims = Jwts.parser().verifyWith(getSigningKey())
                .clock(() -> Date.from(clock.instant())).build().parseSignedClaims(token).getPayload();
        Long userId = Long.valueOf(claims.getSubject());
        if (userId <= 0 || claims.getExpiration() == null || claims.get("epoch", String.class) == null) throw new IllegalArgumentException("Invalid token identity");
        return new TokenIdentity(userId, java.util.UUID.fromString(claims.get("epoch", String.class)));
    }

    public boolean validateToken(String token) {
        try { getIdentityFromJwt(token); return true; }
        catch (RuntimeException exception) { return false; }
    }
}
