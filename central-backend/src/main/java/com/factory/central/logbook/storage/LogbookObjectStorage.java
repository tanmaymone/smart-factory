package com.factory.central.logbook.storage;

import java.io.InputStream;

public interface LogbookObjectStorage {

    void putObject(String key, byte[] content, String contentType);

    StoredObject openObject(String key);

    ObjectMetadata statObject(String key);

    void deleteObject(String key);

    record StoredObject(InputStream stream, long contentLength, String contentType) {}

    record ObjectMetadata(long contentLength, String contentType) {}
}