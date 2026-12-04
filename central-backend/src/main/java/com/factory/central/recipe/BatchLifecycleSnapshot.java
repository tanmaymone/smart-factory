package com.factory.central.recipe;

import java.util.UUID;

public record BatchLifecycleSnapshot(String status, UUID currentPhaseId, long phaseHistoryCount) {}