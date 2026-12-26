package com.factory.edge.opcua;

import static org.eclipse.milo.opcua.stack.core.types.builtin.unsigned.Unsigned.uint;

import org.eclipse.milo.opcua.sdk.client.subscriptions.OpcUaSubscription;
import org.eclipse.milo.opcua.stack.core.types.builtin.StatusCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Keeps a data subscription from expiring on the server's default ~60s lifetime. */
final class SubscriptionLifetime {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionLifetime.class);

    /** 500ms publishing interval × 20 = 10s keep-alive. */
    private static final int MAX_KEEP_ALIVE_COUNT = 20;

    /** 500ms × 1200 = 10 min. Must be at least 3× keep-alive. */
    private static final int LIFETIME_COUNT = 1_200;

    private SubscriptionLifetime() {}

    static void configure(OpcUaSubscription subscription, Runnable onFailed) {
        subscription.setLifetimeAndKeepAliveCalculated(false);
        subscription.setMaxKeepAliveCount(uint(MAX_KEEP_ALIVE_COUNT));
        subscription.setLifetimeCount(uint(LIFETIME_COUNT));
        if (onFailed == null) {
            return;
        }
        subscription.setSubscriptionListener(
                new OpcUaSubscription.SubscriptionListener() {
                    @Override
                    public void onWatchdogTimerElapsed(OpcUaSubscription ignored) {
                        onFailed.run();
                    }

                    @Override
                    public void onTransferFailed(OpcUaSubscription ignored, StatusCode status) {
                        log.warn("OPC UA subscription transfer failed status={}", status);
                        onFailed.run();
                    }

                    @Override
                    public void onStatusChanged(OpcUaSubscription ignored, StatusCode status) {
                        if (status != null && status.isBad()) {
                            log.warn("OPC UA subscription status {}", status);
                            onFailed.run();
                        }
                    }
                });
    }

    static void logRevised(OpcUaSubscription subscription) {
        log.info(
                "OPC UA subscription revisedPublishingIntervalMs={} revisedLifetimeCount={} revisedMaxKeepAlive={}",
                subscription.getRevisedPublishingInterval().orElse(null),
                subscription.getRevisedLifetimeCount().orElse(null),
                subscription.getRevisedMaxKeepAliveCount().orElse(null));
    }
}
