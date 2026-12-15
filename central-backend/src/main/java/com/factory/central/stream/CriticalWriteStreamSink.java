package com.factory.central.stream;

public interface CriticalWriteStreamSink {

    void publishCriticalWriteUpdate(CriticalWriteUpdateEvent event);
}