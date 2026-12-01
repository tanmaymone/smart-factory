package com.factory.central.logbook.webauthn;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.webauthn4j.util.Base64UrlUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M52")
class WebAuthnAssertionVerifierTest {

    private static final String ORIGIN = "http://localhost:3000";
    private static final String RP_ID = "localhost";

    private WebAuthnAssertionVerifier verifier;
    private LogbookProperties properties;

    @BeforeEach
    void setUp() {
        properties = new LogbookProperties();
        properties.getWebauthn().setAllowedOrigins(ORIGIN);
        properties.getWebauthn().setRpId(RP_ID);
        verifier = new WebAuthnAssertionVerifier(properties, new ObjectMapper(), new WebAuthnSignCountPolicy());
    }

    @Test
    void verifiesValidAssertion() throws Exception {
        String challengeB64 = Base64UrlUtil.encodeToString("challenge-bytes-32-chars-padded!".getBytes());
        WebAuthnRegistrationTestSupport.RegistrationPayload reg = WebAuthnRegistrationTestSupport.build(
                challengeB64, ORIGIN, RP_ID, 0, WebAuthnRegistrationTestSupport.UvMode.REQUIRED);
        WebAuthnRegistrationVerifier registrationVerifier =
                new WebAuthnRegistrationVerifier(properties, new ObjectMapper(), new WebAuthnSignCountPolicy());
        byte[] challenge = Base64UrlUtil.decode(challengeB64);
        var registered = registrationVerifier.verify(
                challenge,
                reg.clientDataJsonBase64Url(),
                reg.attestationObjectBase64Url(),
                reg.credentialId());
        WebAuthnAssertionTestSupport.AssertionPayload assertion = WebAuthnAssertionTestSupport.buildGet(
                reg, challengeB64, ORIGIN, RP_ID, 1, WebAuthnAssertionTestSupport.UvMode.REQUIRED, false);
        var verified = verifier.verify(
                challenge,
                assertion.clientDataJsonBase64Url(),
                assertion.authenticatorDataBase64Url(),
                assertion.signatureBase64Url(),
                assertion.credentialId(),
                null,
                null,
                0);
        assertThatCode(() -> verifier.verifySignature(registered.publicKeyCose(), verified))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsUvAbsent() throws Exception {
        String challengeB64 = Base64UrlUtil.encodeToString("challenge-bytes-32-chars-padded!".getBytes());
        WebAuthnRegistrationTestSupport.RegistrationPayload reg = WebAuthnRegistrationTestSupport.build(
                challengeB64, ORIGIN, RP_ID, 0, WebAuthnRegistrationTestSupport.UvMode.REQUIRED);
        WebAuthnAssertionTestSupport.AssertionPayload assertion = WebAuthnAssertionTestSupport.buildGet(
                reg, challengeB64, ORIGIN, RP_ID, 1, WebAuthnAssertionTestSupport.UvMode.ABSENT, false);
        assertThatThrownBy(() -> verifier.verify(
                        Base64UrlUtil.decode(challengeB64),
                        assertion.clientDataJsonBase64Url(),
                        assertion.authenticatorDataBase64Url(),
                        assertion.signatureBase64Url(),
                        assertion.credentialId(),
                        null,
                        null,
                        0))
                .isInstanceOf(LogbookException.class)
                .matches(ex -> LogbookErrorCode.WEBAUTHN_USER_VERIFICATION_REQUIRED.equals(((LogbookException) ex).getCode()));
    }
}