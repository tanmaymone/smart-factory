package com.factory.central.access;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

public interface ActorLookup {

    Optional<ActorSummary> findByActorId(String actorId);

    Map<String, ActorSummary> findAllByActorIds(Collection<String> actorIds);

    record ActorSummary(String actorId, String displayName, ActorRole role, boolean enabled) {}
}