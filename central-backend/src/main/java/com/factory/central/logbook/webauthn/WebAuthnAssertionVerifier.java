package com.factory.central.logbook.webauthn;

import com.factory.central.access.TokenHashing;
import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.webauthn4j.converter.AuthenticatorDataConverter;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.data.attestation.authenticator.AuthenticatorData;
import com.webauthn4j.data.attestation.authenticator.COSEKey;
import com.webauthn4j.data.attestation.authenticator.EC2COSEKey;
import com.webauthn4j.util.Base64UrlUtil;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.util.Arrays;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class WebAuthnAssertionVerifier {

    private final LogbookProperties properties;
    private final ObjectMapper objectMapper;
    private final WebAuthnSignCountPolicy signCountPolicy;
    private final ObjectConverter objectConverter;
    private final AuthenticatorDataConverter authenticatorDataConverter;

    public WebAuthnAssertionVerifier(
            LogbookProperties properties, ObjectMapper objectMapper, WebAuthnSignCountPolicy signCountPolicy) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.signCountPolicy = signCountPolicy;
        this.objectConverter = new ObjectConverter();
        this.authenticatorDataConverter = new AuthenticatorDataConverter(objectConverter);
    }

    public VerifiedAssertion verify(
            byte[] expectedChallenge,
            String clientDataJsonB64,
            String authenticatorDataB64,
            String signatureB64,
            byte[] rawId,
            byte[] userHandle,
            byte[] expectedUserHandle,
            long storedSignCount) {
        if (clientDataJsonB64 == null
                || clientDataJsonB64.isBlank()
                || authenticatorDataB64 == null
                || authenticatorDataB64.isBlank()
                || signatureB64 == null
                || signatureB64.isBlank()) {
            throw invalidAssertion("missing assertion payload");
        }
        byte[] clientDataBytes;
        byte[] authDataBytes;
        byte[] signatureBytes;
        try {
            clientDataBytes = Base64UrlUtil.decode(clientDataJsonB64);
            authDataBytes = Base64UrlUtil.decode(authenticatorDataB64);
            signatureBytes = Base64UrlUtil.decode(signatureB64);
        } catch (Exception ex) {
            throw invalidAssertion("malformed base64url");
        }
        JsonNode clientData;
        try {
            clientData = objectMapper.readTree(clientDataBytes);
        } catch (Exception ex) {
            throw invalidAssertion("malformed clientDataJSON");
        }
        String type = text(clientData, "type");
        if (!"webauthn.get".equals(type)) {
            throw invalidAssertion("clientDataJSON type must be webauthn.get");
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
        AuthenticatorData authData;
        try {
            authData = authenticatorDataConverter.convert(authDataBytes);
        } catch (Exception ex) {
            throw invalidAssertion("malformed authenticatorData");
        }
        if (!authData.isFlagUP()) {
            throw uvRequired();
        }
        if (!authData.isFlagUV()) {
            throw uvRequired();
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
        signCountPolicy.assertMonotonic(storedSignCount, signCount);
        if (userHandle != null && userHandle.length > 0 && expectedUserHandle != null) {
            if (!MessageDigest.isEqual(userHandle, expectedUserHandle)) {
                throw invalidAssertion("userHandle does not match credential");
            }
        }
        return new VerifiedAssertion(signCount, authDataBytes, clientDataBytes, signatureBytes, rawId);
    }

    public void verifySignature(byte[] publicKeyCose, VerifiedAssertion assertion) {
        try {
            COSEKey coseKey = objectConverter.getCborConverter().readValue(publicKeyCose, COSEKey.class);
            if (!(coseKey instanceof EC2COSEKey ec2)) {
                throw invalidAssertion("unsupported credential key type");
            }
            PublicKey publicKey = ec2.getPublicKey();
            byte[] signed = new byte[assertion.authenticatorData().length + 32];
            System.arraycopy(assertion.authenticatorData(), 0, signed, 0, assertion.authenticatorData().length);
            System.arraycopy(sha256(assertion.clientDataJson()), 0, signed, assertion.authenticatorData().length, 32);
            Signature verifier = Signature.getInstance("SHA256withECDSA");
            verifier.initVerify(publicKey);
            verifier.update(signed);
            if (!verifier.verify(assertion.signature())) {
                throw new LogbookException(
                        LogbookErrorCode.WEBAUTHN_SIGNATURE_INVALID,
                        "WebAuthn assertion signature verification failed",
                        HttpStatus.UNAUTHORIZED);
            }
        } catch (LogbookException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new LogbookException(
                    LogbookErrorCode.WEBAUTHN_SIGNATURE_INVALID,
                    "WebAuthn assertion signature verification failed",
                    HttpStatus.UNAUTHORIZED);
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? "" : value.asText("");
    }

    private static LogbookException invalidAssertion(String detail) {
        return new LogbookException(
                LogbookErrorCode.WEBAUTHN_ASSERTION_INVALID,
                "WebAuthn assertion is invalid: " + detail,
                HttpStatus.BAD_REQUEST);
    }

    private static LogbookException uvRequired() {
        return new LogbookException(
                LogbookErrorCode.WEBAUTHN_USER_VERIFICATION_REQUIRED,
                "WebAuthn user verification is required",
                HttpStatus.BAD_REQUEST);
    }

    private static byte[] sha256(byte[] value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest(value);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static byte[] sha256(String value) {
        return sha256(value.getBytes(StandardCharsets.UTF_8));
    }

    public record VerifiedAssertion(
            long signCount, byte[] authenticatorData, byte[] clientDataJson, byte[] signature, byte[] rawId) {}
}