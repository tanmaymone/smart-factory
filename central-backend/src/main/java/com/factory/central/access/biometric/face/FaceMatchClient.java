package com.factory.central.access.biometric.face;

public interface FaceMatchClient {

    double similarity(byte[] referenceImage, byte[] probeImage, String contentType);
}