package com.factory.central.access.biometric.webauthn;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.webauthn4j.converter.AuthenticatorDataConverter;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.data.attestation.authenticator.AuthenticatorData;
import com.webauthn4j.util.Base64UrlUtil;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.Signature;
public final class WebAuthnAssertionTestSupport {

    private static final ObjectConverter OBJECT_CONVERTER = new ObjectConverter();
    private static final AuthenticatorDataConverter AUTH_DATA_CONVERTER =
            new AuthenticatorDataConverter(OBJECT_CONVERTER);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public enum UvMode {
        REQUIRED,
        ABSENT
    }

    public record AssertionPayload(
            String credentialIdBase64Url,
            String rawIdBase64Url,
            String clientDataJsonBase64Url,
            String authenticatorDataBase64Url,
            String signatureBase64Url,
            byte[] credentialId) {}

    private WebAuthnAssertionTestSupport() {}

    public static AssertionPayload buildGet(
            WebAuthnRegistrationTestSupport.RegistrationPayload credential,
            String challengeBase64Url,
            String origin,
            String rpId,
            long signCount,
            UvMode uvMode,
            boolean badSignature)
            throws Exception {
        byte flags = (byte) AuthenticatorData.BIT_UP;
        if (uvMode == UvMode.REQUIRED) {
            flags = (byte) (flags | AuthenticatorData.BIT_UV);
        }
        AuthenticatorData authData =
                new AuthenticatorData(sha256(rpId), flags, signCount, (AttestedCredentialData) null);
        byte[] authDataBytes = AUTH_DATA_CONVERTER.convert(authData);

        ObjectNode clientData = MAPPER.createObjectNode();
        clientData.put("type", "webauthn.get");
        clientData.put("challenge", challengeBase64Url);
        clientData.put("origin", origin);
        byte[] clientDataBytes = MAPPER.writeValueAsBytes(clientData);

        byte[] signed = new byte[authDataBytes.length + 32];
        System.arraycopy(authDataBytes, 0, signed, 0, authDataBytes.length);
        System.arraycopy(sha256(clientDataBytes), 0, signed, authDataBytes.length, 32);

        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(credential.keyPair().getPrivate());
        signer.update(signed);
        byte[] signature = badSignature ? new byte[64] : signer.sign();

        String rawId = credential.rawIdBase64Url();
        return new AssertionPayload(
                rawId,
                rawId,
                Base64UrlUtil.encodeToString(clientDataBytes),
                Base64UrlUtil.encodeToString(authDataBytes),
                Base64UrlUtil.encodeToString(signature),
                credential.credentialId());
    }

    public static String verifyRequestJson(
            String challengeId, AssertionPayload payload, String userHandleBase64Url) throws Exception {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("challengeId", challengeId);
        root.put("id", payload.credentialIdBase64Url());
        root.put("rawId", payload.rawIdBase64Url());
        root.put("type", "public-key");
        ObjectNode response = root.putObject("response");
        response.put("clientDataJSON", payload.clientDataJsonBase64Url());
        response.put("authenticatorData", payload.authenticatorDataBase64Url());
        response.put("signature", payload.signatureBase64Url());
        if (userHandleBase64Url != null) {
            response.put("userHandle", userHandleBase64Url);
        }
        return MAPPER.writeValueAsString(root);
    }

    private static byte[] sha256(String value) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        return digest.digest(value.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] sha256(byte[] value) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        return digest.digest(value);
    }
}