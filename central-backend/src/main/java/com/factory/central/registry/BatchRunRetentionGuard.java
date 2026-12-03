package com.factory.central.registry;

import org.springframework.lang.Nullable;

/** M6.1 replaces no-op when recipe module is present. */
public interface BatchRunRetentionGuard {

  /** When {@code lineId} is null, counts all batch_run rows for {@code siteId}. */
  long batchRunCount(String siteId, @Nullable String lineId);
}