package com.factory.central.logbook.auth;

import com.factory.central.access.TokenHashing;
import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

@Service
public class RoundStepUpTokenService {

    private static final Logger log = LoggerFactory.getLogger(RoundStepUpTokenService.class);
    private static final int MIN_SECRET_BYTES = 32;

    private final LogbookProperties properties;
    private final Clock clock;
    private final SecretKeySpec signingKey;

    public RoundStepUpTokenService(LogbookProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
        this.signingKey = resolveSigningKey(properties.getStepUp().getSecret());
    }

    public Instant writeStepUpCookie(String actorId, HttpServletRequest request, HttpServletResponse response) {
        long exp = clock.instant().getEpochSecond() + properties.getStepUp().getTtlSeconds();
        String payload = actorId + "|" + exp;
        String mac = hmacHex(payload);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString((payload + "|" + mac).getBytes(StandardCharsets.UTF_8));
        ResponseCookie cookie = ResponseCookie.from(properties.getStepUp().getCookieName(), token)
                .httpOnly(true)
                .secure(request.isSecure())
                .path("/")
                .maxAge(properties.getStepUp().getTtlSeconds())
                .sameSite("Lax")
                .build();
        response.addHeader("Set-Cookie", cookie.toString());
        return Instant.ofEpochSecond(exp);
    }

    public void requireValidStepUp(String actorId, HttpServletRequest request) {
        String cookieName = properties.getStepUp().getCookieName();
        String raw = readCookie(request, cookieName);
        if (raw == null || raw.isBlank()) {
            throw new LogbookException(
                    LogbookErrorCode.ROUND_STEP_UP_REQUIRED,
                    "Biometric round step-up cookie is required",
                    HttpStatus.FORBIDDEN);
        }
        String decoded;
        try {
            decoded = new String(Base64.getUrlDecoder().decode(raw), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            throw invalidStepUp();
        }
        String[] parts = decoded.split("\\|");
        if (parts.length != 3) {
            throw invalidStepUp();
        }
        String tokenActorId = parts[0];
        long exp;
        try {
            exp = Long.parseLong(parts[1]);
        } catch (NumberFormatException ex) {
            throw invalidStepUp();
        }
        String expectedMac = hmacHex(tokenActorId + "|" + exp);
        if (!TokenHashing.constantTimeEquals(expectedMac, parts[2])) {
            throw invalidStepUp();
        }
        if (clock.instant().getEpochSecond() > exp) {
            throw new LogbookException(
                    LogbookErrorCode.ROUND_STEP_UP_EXPIRED,
                    "Biometric round step-up cookie has expired",
                    HttpStatus.FORBIDDEN);
        }
        if (!tokenActorId.equals(actorId)) {
            throw new LogbookException(
                    LogbookErrorCode.ROUND_STEP_UP_MISMATCH,
                    "Biometric round step-up cookie does not match authenticated actor",
                    HttpStatus.FORBIDDEN);
        }
    }

    private LogbookException invalidStepUp() {
        return new LogbookException(
                LogbookErrorCode.ROUND_STEP_UP_INVALID,
                "Biometric round step-up cookie is invalid",
                HttpStatus.FORBIDDEN);
    }

    private String hmacHex(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(signingKey);
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static SecretKeySpec resolveSigningKey(String configuredSecret) {
        if (configuredSecret == null || configuredSecret.isBlank()) {
            byte[] ephemeral = new byte[MIN_SECRET_BYTES];
            new SecureRandom().nextBytes(ephemeral);
            log.warn(
                    "app.logbook.step-up.secret is blank; generated ephemeral 256-bit HMAC key (step-up cookies will invalidate on restart)");
            return new SecretKeySpec(ephemeral, "HmacSHA256");
        }
        byte[] keyBytes = configuredSecret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("app.logbook.step-up.secret must be at least 32 bytes when configured");
        }
        return new SecretKeySpec(keyBytes, "HmacSHA256");
    }

    private static String readCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}