package com.factory.central.access;

import java.util.Optional;

public interface ActorLookup {

    Optional<ActorSummary> findByActorId(String actorId);

    record ActorSummary(String actorId, String displayName, ActorRole role, boolean enabled) {}
}