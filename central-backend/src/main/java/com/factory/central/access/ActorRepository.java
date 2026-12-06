package com.factory.central.access;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ActorRepository extends JpaRepository<ActorEntity, String> {

    long countByRole(ActorRole role);

    @Query(
            value =
                    """
                    SELECT actor_id FROM actors
                    WHERE role = :role AND enabled = true
                    ORDER BY actor_id FOR UPDATE
                    """,
            nativeQuery = true)
    List<String> findEnabledIdsByRoleForUpdate(@Param("role") String role);
}
