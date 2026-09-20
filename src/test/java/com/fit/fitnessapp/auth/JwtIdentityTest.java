package com.fit.fitnessapp.auth;

import com.fit.fitnessapp.auth.infrastructure.config.SecurityProperties;
import com.fit.fitnessapp.auth.infrastructure.utils.JwtCore;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

class JwtIdentityTest {
    private static final String KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";

    @Test
    void signedUsernameOnlyTokenCannotAuthenticateARecreatedAccount() {
        var jwt = new JwtCore(new SecurityProperties(KEY, Duration.ofHours(1), null, null));
        String legacy = Jwts.builder().subject("reused-name")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(KEY))).compact();
        assertThat(jwt.validateToken(legacy)).isFalse();
    }
}
