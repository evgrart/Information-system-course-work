CREATE OR REPLACE FUNCTION lf_verification_guard() RETURNS trigger
LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
DECLARE v_actor bigint;
BEGIN
    IF TG_OP<>'INSERT' AND OLD.state<>'pending' THEN
      RAISE EXCEPTION 'Изменение истории запрещено';
    END IF;
    IF TG_OP='DELETE' THEN
      RETURN OLD;
    END IF;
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

CREATE OR REPLACE TRIGGER lf_verification_guard BEFORE INSERT OR UPDATE OR DELETE ON lf_verifications
    FOR EACH ROW EXECUTE FUNCTION lf_verification_guard();
