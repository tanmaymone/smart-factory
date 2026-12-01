package com.factory.central.logbook.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("SF-M52")
class RoundStepUpTokenServiceTest {

    @Test
    void blankSecretGeneratesEphemeralKeyAndRoundTrip() {
        LogbookProperties properties = new LogbookProperties();
        properties.getStepUp().setSecret("");
        Clock clock = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);
        RoundStepUpTokenService service = new RoundStepUpTokenService(properties, clock);
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.writeStepUpCookie("operator@factory.com", request, response);
        String setCookie = response.getHeader("Set-Cookie");
        assertThat(setCookie).contains("SF_ROUND_STEPUP=");
        MockHttpServletRequest verifyRequest = new MockHttpServletRequest();
        String token = extractCookieValue(setCookie);
        verifyRequest.setCookies(new Cookie("SF_ROUND_STEPUP", token));
        service.requireValidStepUp("operator@factory.com", verifyRequest);
    }

    @Test
    void rejectsMismatchedActor() {
        LogbookProperties properties = new LogbookProperties();
        properties.getStepUp().setSecret("01234567890123456789012345678901");
        Clock clock = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);
        RoundStepUpTokenService service = new RoundStepUpTokenService(properties, clock);
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.writeStepUpCookie("operator@factory.com", new MockHttpServletRequest(), response);
        MockHttpServletRequest verifyRequest = new MockHttpServletRequest();
        verifyRequest.setCookies(new Cookie("SF_ROUND_STEPUP", extractCookieValue(response.getHeader("Set-Cookie"))));
        assertThatThrownBy(() -> service.requireValidStepUp("other@factory.com", verifyRequest))
                .isInstanceOf(LogbookException.class)
                .extracting("code")
                .isEqualTo(LogbookErrorCode.ROUND_STEP_UP_MISMATCH);
    }

  @Test
  void configuredSecretTooShortFailsFast() {
        LogbookProperties properties = new LogbookProperties();
        properties.getStepUp().setSecret("short");
        assertThatThrownBy(() -> new RoundStepUpTokenService(properties, Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class);
    }

    private static String extractCookieValue(String setCookie) {
        int start = setCookie.indexOf('=');
        int end = setCookie.indexOf(';');
        return setCookie.substring(start + 1, end < 0 ? setCookie.length() : end);
    }
}