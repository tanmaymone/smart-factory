package com.factory.central.access.biometric.webauthn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.factory.central.access.AuthProperties;
import com.factory.central.access.AccessErrorCode;
import com.factory.central.access.AccessException;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport.RegistrationPayload;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport.UvMode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.webauthn4j.util.Base64UrlUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M51")
class WebAuthnRegistrationVerifierTest {

    private static final String ORIGIN = "http://localhost:3000";
    private static final String RP_ID = "localhost";

    private WebAuthnRegistrationVerifier verifier;

    @BeforeEach
    void setUp() {
        AuthProperties properties = new AuthProperties();
        properties.getWebauthn().setRpId(RP_ID);
        properties.getWebauthn().setAllowedOrigins(ORIGIN);
        verifier = new WebAuthnRegistrationVerifier(properties, new ObjectMapper(), new WebAuthnSignCountPolicy());
    }

    @Test
    void acceptsValidEs256Registration() throws Exception {
        byte[] challenge = new byte[] {11, 22, 33, 44, 55, 66};
        String challengeB64 = Base64UrlUtil.encodeToString(challenge);
        RegistrationPayload payload =
                WebAuthnRegistrationTestSupport.build(challengeB64, ORIGIN, RP_ID, 0, UvMode.REQUIRED);
        var verified = verifier.verify(
                challenge,
                payload.clientDataJsonBase64Url(),
                payload.attestationObjectBase64Url(),
                payload.credentialId());
        assertThat(verified.signCount()).isZero();
        assertThat(verified.credentialId()).isEqualTo(payload.credentialId());
    }

    @Test
    void rejectsMalformedClientData() {
        byte[] challenge = new byte[] {1, 2, 3, 4};
        assertThatThrownBy(() -> verifier.verify(challenge, "!!!", "!!!", new byte[] {1}))
                .isInstanceOf(AccessException.class);
    }

    @Test
    void rejectsOriginMismatch() throws Exception {
        byte[] challenge = new byte[] {9, 9, 9, 9};
        String challengeB64 = Base64UrlUtil.encodeToString(challenge);
        RegistrationPayload payload =
                WebAuthnRegistrationTestSupport.build(challengeB64, "https://evil.example", RP_ID, 0, UvMode.REQUIRED);
        assertThatThrownBy(() -> verifier.verify(
                        challenge,
                        payload.clientDataJsonBase64Url(),
                        payload.attestationObjectBase64Url(),
                        payload.credentialId()))
                .isInstanceOf(AccessException.class)
                .extracting(ex -> ((AccessException) ex).getCode())
                .isEqualTo("WEBAUTHN_ORIGIN_MISMATCH");
    }

    @Test
    void rejectsUserVerificationAbsent() throws Exception {
        byte[] challenge = new byte[] {7, 7, 7, 7};
        String challengeB64 = Base64UrlUtil.encodeToString(challenge);
        RegistrationPayload payload =
                WebAuthnRegistrationTestSupport.build(challengeB64, ORIGIN, RP_ID, 0, UvMode.ABSENT);
        assertThatThrownBy(() -> verifier.verify(
                        challenge,
                        payload.clientDataJsonBase64Url(),
                        payload.attestationObjectBase64Url(),
                        payload.credentialId()))
                .isInstanceOf(AccessException.class)
                .extracting(ex -> ((AccessException) ex).getCode())
                .isEqualTo("WEBAUTHN_USER_VERIFICATION_REQUIRED");
    }

    @Test
    void rejectsRpIdMismatch() throws Exception {
        byte[] challenge = new byte[] {5, 5, 5, 5};
        String challengeB64 = Base64UrlUtil.encodeToString(challenge);
        RegistrationPayload payload =
                WebAuthnRegistrationTestSupport.build(challengeB64, ORIGIN, "wrong.example", 0, UvMode.REQUIRED);
        assertThatThrownBy(() -> verifier.verify(
                        challenge,
                        payload.clientDataJsonBase64Url(),
                        payload.attestationObjectBase64Url(),
                        payload.credentialId()))
                .isInstanceOf(AccessException.class)
                .extracting(ex -> ((AccessException) ex).getCode())
                .isEqualTo("WEBAUTHN_RP_ID_MISMATCH");
    }
}