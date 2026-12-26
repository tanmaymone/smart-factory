package com.factory.central.exportgate;

public final class ExportBusyException extends RuntimeException {

    public ExportBusyException() {
        super("Export capacity is in use");
    }
}