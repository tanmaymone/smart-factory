package com.factory.central.command;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.command")
public class CommandProperties {

    private long timeoutMs = 30_000;
    private long timeoutSweepMs = 5_000;
    private int timeoutSweepBatchSize = 100;
    private long criticalApprovalTtlMs = 900_000;
    private long criticalApprovalSweepMs = 5_000;
    private int criticalApprovalSweepBatchSize = 100;

    public long getTimeoutMs() {
        return timeoutMs;
    }

    public void setTimeoutMs(long timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    public long getTimeoutSweepMs() {
        return timeoutSweepMs;
    }

    public void setTimeoutSweepMs(long timeoutSweepMs) {
        this.timeoutSweepMs = timeoutSweepMs;
    }

    public int getTimeoutSweepBatchSize() {
        return timeoutSweepBatchSize;
    }

    public void setTimeoutSweepBatchSize(int timeoutSweepBatchSize) {
        this.timeoutSweepBatchSize = timeoutSweepBatchSize;
    }

    public long getCriticalApprovalTtlMs() {
        return criticalApprovalTtlMs;
    }

    public void setCriticalApprovalTtlMs(long criticalApprovalTtlMs) {
        this.criticalApprovalTtlMs = criticalApprovalTtlMs;
    }

    public long getCriticalApprovalSweepMs() {
        return criticalApprovalSweepMs;
    }

    public void setCriticalApprovalSweepMs(long criticalApprovalSweepMs) {
        this.criticalApprovalSweepMs = criticalApprovalSweepMs;
    }

    public int getCriticalApprovalSweepBatchSize() {
        return criticalApprovalSweepBatchSize;
    }

    public void setCriticalApprovalSweepBatchSize(int criticalApprovalSweepBatchSize) {
        this.criticalApprovalSweepBatchSize = criticalApprovalSweepBatchSize;
    }
}