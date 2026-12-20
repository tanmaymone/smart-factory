-- One recipe may not hold both a DRAFT and an APPROVED version; drop stray drafts when approved exists.

UPDATE recipe r
   SET live = FALSE,
       live_version_id = NULL,
       not_live_reason = COALESCE(r.not_live_reason, 'VERSION_SUPERSEDED')
 WHERE r.live = TRUE
   AND r.live_version_id IN (
       SELECT rv.id
         FROM recipe_version rv
        WHERE rv.status = 'DRAFT'
          AND EXISTS (
              SELECT 1
                FROM recipe_version rv_approved
               WHERE rv_approved.recipe_id = rv.recipe_id
                 AND rv_approved.status = 'APPROVED'
          )
   );

DELETE FROM recipe_version rv_draft
 WHERE rv_draft.status = 'DRAFT'
   AND EXISTS (
       SELECT 1
         FROM recipe_version rv_approved
        WHERE rv_approved.recipe_id = rv_draft.recipe_id
          AND rv_approved.status = 'APPROVED'
   );