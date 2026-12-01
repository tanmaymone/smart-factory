package com.factory.central.logbook.webauthn;

import com.factory.central.access.TokenHashing;
import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.webauthn4j.converter.AuthenticationExtensionsClientOutputsConverter;
import com.webauthn4j.converter.AttestationObjectConverter;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.data.attestation.AttestationObject;
import com.webauthn4j.data.attestation.authenticator.AuthenticatorData;
import com.webauthn4j.util.Base64UrlUtil;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class WebAuthnRegistrationVerifier {

    private final LogbookProperties properties;
    private final ObjectMapper objectMapper;
    private final WebAuthnSignCountPolicy signCountPolicy;
    private final AttestationObjectConverter attestationObjectConverter;
    private final ObjectConverter objectConverter;

    public WebAuthnRegistrationVerifier(
            LogbookProperties properties,
            ObjectMapper objectMapper,
            WebAuthnSignCountPolicy signCountPolicy) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.signCountPolicy = signCountPolicy;
        this.objectConverter = new ObjectConverter();
        this.attestationObjectConverter = new AttestationObjectConverter(objectConverter);
        new AuthenticationExtensionsClientOutputsConverter(objectConverter);
    }

    public VerifiedRegistration verify(
            byte[] expectedChallenge,
            String clientDataJsonB64,
            String attestationObjectB64,
            byte[] rawId) {
        if (clientDataJsonB64 == null
                || clientDataJsonB64.isBlank()
                || attestationObjectB64 == null
                || attestationObjectB64.isBlank()) {
            throw invalidAttestation("missing attestation payload");
        }
        byte[] clientDataBytes;
        byte[] attestationBytes;
        try {
            clientDataBytes = Base64UrlUtil.decode(clientDataJsonB64);
            attestationBytes = Base64UrlUtil.decode(attestationObjectB64);
        } catch (Exception ex) {
            throw invalidAttestation("malformed base64url");
        }
        JsonNode clientData;
        try {
            clientData = objectMapper.readTree(clientDataBytes);
        } catch (Exception ex) {
            throw invalidAttestation("malformed clientDataJSON");
        }
        String type = text(clientData, "type");
        if (!"webauthn.create".equals(type)) {
            throw invalidAttestation("clientDataJSON type must be webauthn.create");
        }
        String challenge = text(clientData, "challenge");
        String expectedChallengeB64 = Base64UrlUtil.encodeToString(expectedChallenge);
        if (!TokenHashing.constantTimeEquals(expectedChallengeB64, challenge)) {
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_CHALLENGE_MISMATCH,
                    "WebAuthn challenge does not match",
                    HttpStatus.BAD_REQUEST);
        }
        String origin = text(clientData, "origin");
        List<String> allowed = properties.allowedOriginsList();
        if (origin.isEmpty() || allowed.stream().noneMatch(o -> o.equals(origin))) {
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_ORIGIN_MISMATCH,
                    "WebAuthn origin is not allowed",
                    HttpStatus.BAD_REQUEST);
        }
        AttestationObject attestationObject;
        try {
            attestationObject = attestationObjectConverter.convert(attestationBytes);
        } catch (Exception ex) {
            throw invalidAttestation("malformed attestationObject");
        }
        AuthenticatorData authData = attestationObject.getAuthenticatorData();
        if (!authData.isFlagUP()) {
            throw uvRequired();
        }
        if (!authData.isFlagUV()) {
            throw uvRequired();
        }
        byte[] credentialId = authData.getAttestedCredentialData().getCredentialId();
        if (!MessageDigest.isEqual(credentialId, rawId)) {
            throw invalidAttestation("rawId does not match credential id");
        }
        byte[] rpIdHash = authData.getRpIdHash();
        byte[] expectedRpIdHash = sha256(properties.getWebauthn().getRpId());
        if (!MessageDigest.isEqual(rpIdHash, expectedRpIdHash)) {
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_RP_ID_MISMATCH,
                    "WebAuthn rpId does not match",
                    HttpStatus.BAD_REQUEST);
        }
        long signCount = authData.getSignCount();
        signCountPolicy.assertRegistrationCount(signCount);
        byte[] publicKeyCose =
                objectConverter.getCborConverter().writeValueAsBytes(authData.getAttestedCredentialData().getCOSEKey());
        return new VerifiedRegistration(credentialId, publicKeyCose, signCount);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? "" : value.asText("");
    }

    private static LogbookException invalidAttestation(String detail) {
        return new LogbookException(
                LogbookErrorCode.WEBAUTHN_ATTESTATION_INVALID,
                "WebAuthn attestation is invalid: " + detail,
                HttpStatus.BAD_REQUEST);
    }

    private static LogbookException uvRequired() {
        return new LogbookException(
                LogbookErrorCode.WEBAUTHN_USER_VERIFICATION_REQUIRED,
                "WebAuthn user verification is required",
                HttpStatus.BAD_REQUEST);
    }

    private static byte[] sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    public record VerifiedRegistration(byte[] credentialId, byte[] publicKeyCose, long signCount) {}
}