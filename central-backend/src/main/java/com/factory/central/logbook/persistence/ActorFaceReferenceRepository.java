package com.factory.central.logbook.persistence;

import com.factory.central.logbook.domain.ActorFaceReference;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActorFaceReferenceRepository extends JpaRepository<ActorFaceReference, String> {}