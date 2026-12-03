package com.factory.central.logbook.service;

import java.util.Comparator;
import java.util.UUID;

/** Matches PostgreSQL unsigned 128-bit UUID sort order (DESC). */
public final class UnsignedUuidOrder {

    private UnsignedUuidOrder() {}

    public static Comparator<UUID> descending() {
        return (a, b) -> {
            int msb = Long.compareUnsigned(b.getMostSignificantBits(), a.getMostSignificantBits());
            if (msb != 0) {
                return msb;
            }
            return Long.compareUnsigned(b.getLeastSignificantBits(), a.getLeastSignificantBits());
        };
    }
}