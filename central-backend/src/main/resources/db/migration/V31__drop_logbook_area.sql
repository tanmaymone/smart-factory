-- Unify round logbook scope with registry lines; remove nested logbook_area.

DELETE FROM report_format_version v
 USING report_format f
 WHERE v.format_id = f.id
   AND f.id NOT IN (
       SELECT DISTINCT ON (site_id, line_id, report_scope) id
         FROM report_format
         ORDER BY site_id, line_id, report_scope, created_at ASC, id ASC
   );

DELETE FROM report_format f
 WHERE f.id NOT IN (
     SELECT DISTINCT ON (site_id, line_id, report_scope) id
       FROM report_format
       ORDER BY site_id, line_id, report_scope, created_at ASC, id ASC
 );

ALTER TABLE report_format DROP CONSTRAINT uq_report_format_scope;
ALTER TABLE report_format DROP COLUMN area_id;
ALTER TABLE report_format
    ADD CONSTRAINT uq_report_format_scope UNIQUE (site_id, line_id, report_scope);

ALTER TABLE logbook_equipment DROP CONSTRAINT fk_logbook_equipment_area;
ALTER TABLE logbook_equipment DROP COLUMN area_id;

DROP TABLE logbook_area;