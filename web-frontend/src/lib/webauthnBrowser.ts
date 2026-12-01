function bufferToBase64Url(buffer: ArrayBuffer): string {
  const bytes = new Uint8Array(buffer);
  let binary = "";
  for (const b of bytes) {
    binary += String.fromCharCode(b);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function base64UrlToBuffer(value: string): ArrayBuffer {
  const padded = value.replace(/-/g, "+").replace(/_/g, "/");
  const pad = padded.length % 4 === 0 ? "" : "=".repeat(4 - (padded.length % 4));
  const binary = atob(padded + pad);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

export function isWebAuthnAvailable(): boolean {
  return typeof window !== "undefined" && typeof PublicKeyCredential !== "undefined";
}

export async function webAuthnGetAssertion(options: {
  challenge: string;
  rpId: string;
  timeout: number;
  allowCredentials: { type: string; id: string; transports?: string[] }[];
}): Promise<PublicKeyCredential> {
  const credential = await navigator.credentials.get({
    publicKey: {
      challenge: base64UrlToBuffer(options.challenge),
      rpId: options.rpId,
      timeout: options.timeout,
      userVerification: "required",
      allowCredentials: options.allowCredentials.map((c) => ({
        type: c.type as PublicKeyCredentialType,
        id: base64UrlToBuffer(c.id),
        transports: c.transports as AuthenticatorTransport[] | undefined,
      })),
    },
  });
  if (!(credential instanceof PublicKeyCredential)) {
    throw new Error("WebAuthn assertion missing");
  }
  return credential;
}

export async function webAuthnCreateCredential(
  options: WebAuthnRegisterOptionsLike,
): Promise<PublicKeyCredential> {
  const credential = await navigator.credentials.create({
    publicKey: {
      challenge: base64UrlToBuffer(options.challenge),
      rp: options.rp,
      user: {
        id: base64UrlToBuffer(options.user.id),
        name: options.user.name,
        displayName: options.user.displayName,
      },
      pubKeyCredParams: options.pubKeyCredParams.map((p) => ({
        type: p.type as PublicKeyCredentialType,
        alg: p.alg,
      })),
      timeout: options.timeout,
      attestation: options.attestation as AttestationConveyancePreference,
      authenticatorSelection: {
        ...options.authenticatorSelection,
        residentKey: options.authenticatorSelection.residentKey as ResidentKeyRequirement,
        userVerification: "required",
      },
      excludeCredentials: options.excludeCredentials.map((c) => ({
        type: c.type as PublicKeyCredentialType,
        id: base64UrlToBuffer(c.id),
        transports: c.transports as AuthenticatorTransport[] | undefined,
      })),
    },
  });
  if (!(credential instanceof PublicKeyCredential)) {
    throw new Error("WebAuthn registration missing");
  }
  return credential;
}

export type WebAuthnRegisterOptionsLike = {
  challenge: string;
  rp: { id: string; name: string };
  user: { id: string; name: string; displayName: string };
  pubKeyCredParams: { type: string; alg: number }[];
  timeout: number;
  attestation: string;
  authenticatorSelection: {
    residentKey: string;
    requireResidentKey: boolean;
    userVerification: string;
  };
  excludeCredentials: { type: string; id: string; transports: string[] }[];
};

export function credentialToAssertionPayload(credential: PublicKeyCredential) {
  const response = credential.response as AuthenticatorAssertionResponse;
  return {
    id: credential.id,
    rawId: bufferToBase64Url(credential.rawId),
    type: credential.type,
    response: {
      clientDataJSON: bufferToBase64Url(response.clientDataJSON),
      authenticatorData: bufferToBase64Url(response.authenticatorData),
      signature: bufferToBase64Url(response.signature),
      userHandle: response.userHandle ? bufferToBase64Url(response.userHandle) : null,
    },
  };
}

export function credentialToRegistrationPayload(credential: PublicKeyCredential) {
  const response = credential.response as AuthenticatorAttestationResponse;
  const transports =
    "getTransports" in response && typeof response.getTransports === "function"
      ? response.getTransports()
      : [];
  return {
    id: credential.id,
    rawId: bufferToBase64Url(credential.rawId),
    type: credential.type,
    transports,
    response: {
      clientDataJSON: bufferToBase64Url(response.clientDataJSON),
      attestationObject: bufferToBase64Url(response.attestationObject),
    },
  };
}