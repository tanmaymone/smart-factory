package com.factory.central.access.biometric.webauthn;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.factory.central.access.AccessException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M51")
class WebAuthnSignCountPolicyTest {

    private final WebAuthnSignCountPolicy policy = new WebAuthnSignCountPolicy();

    @Test
    void acceptsSyncedPasskeyZeroToZero() {
        assertThatCode(() -> policy.assertMonotonic(0, 0)).doesNotThrowAnyException();
    }

    @Test
    void acceptsMonotonicIncrease() {
        assertThatCode(() -> policy.assertMonotonic(0, 1)).doesNotThrowAnyException();
        assertThatCode(() -> policy.assertMonotonic(5, 6)).doesNotThrowAnyException();
    }

    @Test
    void rejectsRegressionAndNegative() {
        assertThatThrownBy(() -> policy.assertMonotonic(5, 5)).isInstanceOf(AccessException.class);
        assertThatThrownBy(() -> policy.assertMonotonic(5, 4)).isInstanceOf(AccessException.class);
        assertThatThrownBy(() -> policy.assertRegistrationCount(-1)).isInstanceOf(AccessException.class);
    }
}