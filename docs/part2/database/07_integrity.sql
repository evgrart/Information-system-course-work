-- UC-03, шаги 4–6. Связь с заявкой определяет участников закрытого диалога.
CREATE OR REPLACE TRIGGER lf_conversation_claim_immutable
    BEFORE UPDATE OF claim_id ON lf_conversations
    FOR EACH ROW WHEN (OLD.claim_id IS DISTINCT FROM NEW.claim_id)
    EXECUTE FUNCTION lf_immutable();

CREATE OR REPLACE FUNCTION lf_transfer_guard() RETURNS trigger
LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
BEGIN
    IF TG_OP='UPDATE' THEN
      -- UC-03 A5. После первого подтверждения обычная отмена недоступна.
      IF (OLD.finder_confirmed_at IS NOT NULL AND OLD.finder_confirmed_at IS DISTINCT FROM NEW.finder_confirmed_at)
         OR (OLD.owner_confirmed_at IS NOT NULL AND OLD.owner_confirmed_at IS DISTINCT FROM NEW.owner_confirmed_at) THEN
        RAISE EXCEPTION 'Изменение истории запрещено';
      END IF;
      IF NEW.claim_id<>OLD.claim_id OR OLD.completed_at IS NOT NULL THEN
        RAISE EXCEPTION 'Завершённая передача и её участники неизменяемы';
      END IF;
    END IF;
    IF TG_OP='INSERT' AND (NEW.finder_confirmed_at IS NOT NULL OR NEW.owner_confirmed_at IS NOT NULL OR
      NOT EXISTS (SELECT 1 FROM lf_claims WHERE id=NEW.claim_id AND state='accepted')) THEN
      RAISE EXCEPTION 'Передача создаётся только после согласования заявки';
    END IF;
    IF NEW.moderator_id IS NOT NULL THEN
      PERFORM lf_assert_moderator(NEW.moderator_id);
      IF EXISTS (SELECT 1 FROM lf_claims c JOIN lf_listings l ON l.id=c.listing_id WHERE c.id=NEW.claim_id
        AND NEW.moderator_id IN (c.claimant_id,l.author_id)) THEN RAISE EXCEPTION 'Саморазрешение спора запрещено'; END IF;
    END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE TRIGGER lf_transfer_guard BEFORE INSERT OR UPDATE ON lf_transfers
    FOR EACH ROW EXECUTE FUNCTION lf_transfer_guard();

-- Повтор того же подтверждения сохраняет исходную отметку.
CREATE OR REPLACE FUNCTION lf_confirm_transfer(p_transfer bigint,p_user bigint) RETURNS boolean
LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
DECLARE v_transfer lf_transfers%ROWTYPE; v_claim lf_claims%ROWTYPE; v_listing lf_listings%ROWTYPE;
BEGIN
    SELECT c.* INTO STRICT v_claim FROM lf_claims c JOIN lf_transfers t ON t.claim_id=c.id WHERE t.id=p_transfer;
    SELECT * INTO STRICT v_listing FROM lf_listings WHERE id=v_claim.listing_id FOR UPDATE;
    SELECT * INTO STRICT v_transfer FROM lf_transfers WHERE id=p_transfer FOR UPDATE;
    PERFORM lf_assert_user(p_user,false);
    IF p_user NOT IN (v_claim.claimant_id,v_listing.author_id) THEN RAISE EXCEPTION 'Нет доступа к передаче'; END IF;
    IF v_transfer.completed_at IS NOT NULL THEN RETURN true; END IF;
    IF v_claim.state<>'accepted' OR v_listing.state<>'reserved' THEN RAISE EXCEPTION 'Передача не согласована'; END IF;
    IF p_user=v_listing.author_id THEN
      IF v_transfer.finder_confirmed_at IS NOT NULL THEN RETURN false; END IF;
      v_transfer.finder_confirmed_at:=clock_timestamp();
    ELSE
      IF v_transfer.owner_confirmed_at IS NOT NULL THEN RETURN false; END IF;
      v_transfer.owner_confirmed_at:=clock_timestamp();
    END IF;
    IF v_transfer.finder_confirmed_at IS NOT NULL AND v_transfer.owner_confirmed_at IS NOT NULL THEN
      v_transfer.completed_at:=clock_timestamp();
      UPDATE lf_claims SET state='fulfilled' WHERE id=v_claim.id;
      UPDATE lf_listings SET state='returned' WHERE id=v_listing.id;
      INSERT INTO lf_outbox_events(kind,aggregate_id,payload) VALUES ('found.returned',v_listing.id,jsonb_build_object('claim_id',v_claim.id));
    END IF;
    UPDATE lf_transfers SET finder_confirmed_at=v_transfer.finder_confirmed_at,owner_confirmed_at=v_transfer.owner_confirmed_at,
      completed_at=v_transfer.completed_at WHERE id=p_transfer;
    RETURN v_transfer.completed_at IS NOT NULL;
END $$;
