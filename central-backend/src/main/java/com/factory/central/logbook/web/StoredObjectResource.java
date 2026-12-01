package com.factory.central.logbook.web;

import com.factory.central.logbook.storage.LogbookObjectStorage.StoredObject;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.core.io.AbstractResource;

final class StoredObjectResource extends AbstractResource {

    private final StoredObject stored;

    StoredObjectResource(StoredObject stored) {
        this.stored = stored;
    }

    @Override
    public String getDescription() {
        return "logbook-evidence";
    }

    @Override
    public InputStream getInputStream() throws IOException {
        return stored.stream();
    }

    @Override
    public long contentLength() {
        return stored.contentLength();
    }
}