\set ON_ERROR_STOP on
\if :{?schema}
\else
  \set schema s465826
\endif
BEGIN;
SET LOCAL search_path TO :"schema", pg_catalog;
DO $$ BEGIN
 IF obj_description('lf_users'::regclass,'pg_class') IS DISTINCT FROM 'poteryashki.course.v1' THEN
   RAISE EXCEPTION 'Отсутствует маркер курсовой; обновление запрещено';
 END IF;
END $$;
\ir verification_guard.sql
DROP TRIGGER IF EXISTS lf_verification_decision_immutable ON lf_verifications;
ALTER TABLE lf_verifications DROP COLUMN IF EXISTS reviewer_id;
DO $$ BEGIN
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='lf_verifications'::regclass
                AND pg_get_constraintdef(oid) LIKE '%reviewed_at IS NULL%') THEN
   ALTER TABLE lf_verifications ADD CHECK ((state='pending')=(reviewed_at IS NULL));
 END IF;
END $$;
COMMIT;
