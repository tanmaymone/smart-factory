package com.factory.central.hmi.storage;

import java.io.InputStream;

public interface HmiObjectStorage {

    void putObject(String key, byte[] content, String contentType);

    StoredObject openObject(String key);

    void deleteQuietly(String key);

    record StoredObject(InputStream stream, String contentType, long contentLength) {}
}