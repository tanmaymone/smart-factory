package com.factory.central.access.biometric.storage;

import java.io.InputStream;

public interface BiometricObjectStorage {

    void putObject(String key, byte[] content, String contentType);

    byte[] getObjectBytes(String key);

    void deleteObject(String key);
}