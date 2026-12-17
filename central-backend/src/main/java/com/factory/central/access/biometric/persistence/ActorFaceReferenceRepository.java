package com.factory.central.access.biometric.persistence;

import com.factory.central.access.biometric.domain.ActorFaceReference;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActorFaceReferenceRepository extends JpaRepository<ActorFaceReference, String> {}