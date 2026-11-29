package com.factory.central.cache;

public record TagFreshness(Long ageMs, boolean stale, String staleReason) {

    public static final class StaleReason {
        public static final String EDGE_OFFLINE = "EDGE_OFFLINE";
        public static final String EDGE_BACKOFF = "EDGE_BACKOFF";
        public static final String EDGE_SECURITY_REJECTED = "EDGE_SECURITY_REJECTED";
        public static final String TAG_EXPIRED = "TAG_EXPIRED";

        private StaleReason() {}
    }
}