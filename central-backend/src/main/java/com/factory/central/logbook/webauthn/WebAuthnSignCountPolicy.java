package com.factory.central.logbook.webauthn;

import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class WebAuthnSignCountPolicy {

    public void assertRegistrationCount(long signCount) {
        if (signCount < 0) {
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_SIGN_COUNT_INVALID,
                    "WebAuthn sign count must not be negative",
                    HttpStatus.BAD_REQUEST);
        }
    }

    public void assertMonotonic(long stored, long incoming) {
        if (incoming < 0) {
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_SIGN_COUNT_INVALID,
                    "WebAuthn sign count must not be negative",
                    HttpStatus.BAD_REQUEST);
        }
        if (stored == 0 && incoming == 0) {
            return;
        }
        if (stored > 0 && incoming <= stored) {
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_SIGN_COUNT_REGRESSION,
                    "WebAuthn sign count must increase monotonically",
                    HttpStatus.CONFLICT);
        }
    }
}