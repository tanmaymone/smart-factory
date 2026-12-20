-- Live recipes stay on after repeated auto failures; log intervention for operators.
ALTER TABLE recipe_execution_log
    DROP CONSTRAINT IF EXISTS ck_recipe_exec_outcome;

ALTER TABLE recipe_execution_log
    ADD CONSTRAINT ck_recipe_exec_outcome
        CHECK (outcome IN (
            'MATCHED_DWELL_WAIT',
            'SKIPPED_IN_FLIGHT',
            'SKIPPED_COOLDOWN',
            'BLOCKED_SIGNAL_INVALID',
            'BLOCKED_EDGE_OFFLINE',
            'BLOCKED_STEP_LIMIT',
            'BLOCKED_CRITICAL_TAG',
            'AUTO_DISPATCHED',
            'AUTO_REJECTED_COMMAND',
            'CIRCUIT_TRIPPED',
            'INTERVENTION_REQUIRED'
        ));