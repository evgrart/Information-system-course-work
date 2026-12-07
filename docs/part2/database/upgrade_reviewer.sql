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
CREATE OR REPLACE FUNCTION lf_verification_guard() RETURNS trigger LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
DECLARE v_actor bigint;
BEGIN
    IF NEW.state<>'pending' THEN
      v_actor:=nullif(current_setting('lf.actor_id',true),'')::bigint;
      PERFORM lf_assert_moderator(v_actor);
      IF v_actor=NEW.user_id THEN RAISE EXCEPTION 'Нельзя рассматривать собственный профиль'; END IF;
      IF NEW.state='approved' THEN
        UPDATE lf_users SET state='verified' WHERE id=NEW.user_id AND email_confirmed_at IS NOT NULL AND state='pending';
        IF NOT FOUND THEN RAISE EXCEPTION 'Почта не подтверждена или профиль уже рассмотрен'; END IF;
      END IF;
    END IF;
    RETURN NEW;
END $$;
ALTER TABLE lf_verifications DROP COLUMN IF EXISTS reviewer_id;
DO $$ BEGIN
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='lf_verifications'::regclass
                AND pg_get_constraintdef(oid) LIKE '%reviewed_at IS NULL%') THEN
   ALTER TABLE lf_verifications ADD CHECK ((state='pending')=(reviewed_at IS NULL));
 END IF;
END $$;
COMMIT;
