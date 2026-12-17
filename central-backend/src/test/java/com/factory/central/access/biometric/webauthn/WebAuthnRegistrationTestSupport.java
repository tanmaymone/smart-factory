package com.factory.central.access.biometric.webauthn;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.webauthn4j.converter.AttestationObjectConverter;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.data.attestation.AttestationObject;
import com.webauthn4j.data.attestation.authenticator.AAGUID;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.data.attestation.authenticator.AuthenticatorData;
import com.webauthn4j.data.attestation.authenticator.EC2COSEKey;
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier;
import com.webauthn4j.data.attestation.statement.NoneAttestationStatement;
import com.webauthn4j.util.Base64UrlUtil;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.spec.ECGenParameterSpec;
import java.util.List;

public final class WebAuthnRegistrationTestSupport {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final ObjectConverter OBJECT_CONVERTER = new ObjectConverter();
    private static final AttestationObjectConverter ATTESTATION_CONVERTER =
            new AttestationObjectConverter(OBJECT_CONVERTER);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public enum UvMode {
        REQUIRED,
        ABSENT
    }

    public record RegistrationPayload(
            String credentialIdBase64Url,
            String rawIdBase64Url,
            String clientDataJsonBase64Url,
            String attestationObjectBase64Url,
            byte[] credentialId,
            KeyPair keyPair) {}

    private WebAuthnRegistrationTestSupport() {}

    public static RegistrationPayload build(
            String challengeBase64Url, String origin, String rpId, long signCount, UvMode uvMode)
            throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair keyPair = generator.generateKeyPair();
        EC2COSEKey coseKey = EC2COSEKey.create(keyPair, COSEAlgorithmIdentifier.ES256);

        byte[] credentialId = new byte[32];
        RANDOM.nextBytes(credentialId);
        AttestedCredentialData attested = new AttestedCredentialData(AAGUID.ZERO, credentialId, coseKey);

        byte flags = (byte) (AuthenticatorData.BIT_UP | AuthenticatorData.BIT_AT);
        if (uvMode == UvMode.REQUIRED) {
            flags = (byte) (flags | AuthenticatorData.BIT_UV);
        }
        AuthenticatorData authData =
                new AuthenticatorData(sha256(rpId), flags, signCount, attested);
        AttestationObject attestationObject = new AttestationObject(authData, new NoneAttestationStatement());

        ObjectNode clientData = MAPPER.createObjectNode();
        clientData.put("type", "webauthn.create");
        clientData.put("challenge", challengeBase64Url);
        clientData.put("origin", origin);

        String rawId = Base64UrlUtil.encodeToString(credentialId);
        return new RegistrationPayload(
                rawId,
                rawId,
                Base64UrlUtil.encodeToString(MAPPER.writeValueAsBytes(clientData)),
                Base64UrlUtil.encodeToString(ATTESTATION_CONVERTER.convertToBytes(attestationObject)),
                credentialId,
                keyPair);
    }

    public static String verifyRequestJson(String enrollmentToken, String label, RegistrationPayload payload)
            throws Exception {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("enrollmentToken", enrollmentToken);
        root.put("label", label);
        root.put("id", payload.credentialIdBase64Url());
        root.put("rawId", payload.rawIdBase64Url());
        root.put("type", "public-key");
        root.set("transports", MAPPER.valueToTree(List.of("internal")));
        ObjectNode response = root.putObject("response");
        response.put("clientDataJSON", payload.clientDataJsonBase64Url());
        response.put("attestationObject", payload.attestationObjectBase64Url());
        return MAPPER.writeValueAsString(root);
    }

    public static RegistrationPayload cloneWithChallengeAndRpId(
            String challengeBase64Url, String origin, String rpId, UvMode uvMode) throws Exception {
        return build(challengeBase64Url, origin, rpId, 0, uvMode);
    }

    private static byte[] sha256(String value) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        return digest.digest(value.getBytes(StandardCharsets.UTF_8));
    }
}