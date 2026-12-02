package com.factory.central.access;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ActorLookupService implements ActorLookup {

    private final ActorRepository actorRepository;

    public ActorLookupService(ActorRepository actorRepository) {
        this.actorRepository = actorRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, ActorSummary> findAllByActorIds(Collection<String> actorIds) {
        if (actorIds == null || actorIds.isEmpty()) {
            return Map.of();
        }
        Map<String, ActorSummary> out = new HashMap<>();
        for (String actorId : actorIds) {
            if (actorId == null || actorId.isBlank()) {
                continue;
            }
            actorRepository.findById(actorId.trim()).map(this::toSummary).ifPresent(s -> out.put(s.actorId(), s));
        }
        return Map.copyOf(out);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ActorSummary> findByActorId(String actorId) {
        if (actorId == null || actorId.isBlank()) {
            return Optional.empty();
        }
        return actorRepository.findById(actorId.trim()).map(this::toSummary);
    }

    private ActorSummary toSummary(ActorEntity entity) {
        return new ActorSummary(
                entity.getActorId(),
                entity.getDisplayName(),
                entity.getRole(),
                entity.isEnabled());
    }
}