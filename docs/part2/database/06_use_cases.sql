CREATE OR REPLACE FUNCTION lf_listing_guard() RETURNS trigger LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
BEGIN
    IF NEW.event_at>clock_timestamp() OR NEW.event_until>clock_timestamp() THEN RAISE EXCEPTION 'Время события не может быть в будущем'; END IF;
    IF TG_OP='INSERT' OR (TG_OP='UPDATE' AND NEW.state='pending' AND OLD.state<>'pending') THEN
      PERFORM lf_assert_user(NEW.author_id);
    END IF;
    -- Возврат reserved → published освобождает уже проверенную карточку (UC-03 A5).
    IF NEW.state IN ('published','rejected') AND
       (TG_OP='INSERT' OR (NEW.state<>OLD.state AND (OLD.state,NEW.state)<>('reserved','published'))) THEN
      IF (TG_OP='UPDATE' AND OLD.state<>'pending') OR NEW.moderated_at IS NULL THEN
        RAISE EXCEPTION 'Решение возможно только по объявлению на модерации';
      END IF;
      PERFORM lf_assert_moderator(NEW.moderator_id);
      IF NEW.moderator_id=NEW.author_id THEN RAISE EXCEPTION 'Самомодерация запрещена' USING ERRCODE='42501'; END IF;
    END IF;
    IF TG_OP='UPDATE' THEN
      IF NEW.author_id<>OLD.author_id OR NEW.kind<>OLD.kind THEN RAISE EXCEPTION 'Автор и тип объявления неизменяемы'; END IF;
      IF (NEW.title,NEW.description,NEW.category_id,NEW.location_id,NEW.custodian_org_id,NEW.official_reported_at,NEW.event_at,NEW.event_until)
         IS DISTINCT FROM (OLD.title,OLD.description,OLD.category_id,OLD.location_id,OLD.custodian_org_id,OLD.official_reported_at,OLD.event_at,OLD.event_until) THEN
        IF EXISTS (SELECT 1 FROM lf_auctions WHERE listing_id=OLD.id AND state IN ('scheduled','active','suspended')) OR
           OLD.state IN ('reserved','returned','auctioned') THEN RAISE EXCEPTION 'Объявление участвует в незавершённом процессе'; END IF;
        NEW.state:='pending'; NEW.moderator_id:=NULL; NEW.moderated_at:=NULL;
        PERFORM lf_assert_user(NEW.author_id);
      END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE OR REPLACE TRIGGER lf_listing_guard BEFORE INSERT OR UPDATE ON lf_listings FOR EACH ROW EXECUTE FUNCTION lf_listing_guard();

-- UC-02, шаги 8–9 и A3. Решение и событие для уведомления сохраняются вместе.
CREATE OR REPLACE FUNCTION lf_review_listing(p_listing bigint, p_moderator bigint, p_approve boolean)
RETURNS void LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
DECLARE v_actor text := coalesce(current_setting('lf.actor_id', true), '');
BEGIN
    IF p_approve IS NULL THEN
        RAISE EXCEPTION 'Укажите решение по объявлению';
    END IF;
    -- Триггер аудита берёт ID исполнителя из контекста транзакции.
    PERFORM set_config('lf.actor_id', p_moderator::text, true);
    UPDATE lf_listings
    SET state=CASE WHEN p_approve THEN 'published' ELSE 'rejected' END,
        moderator_id=p_moderator, moderated_at=clock_timestamp()
    WHERE id=p_listing AND state='pending';
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Объявление отсутствует в очереди модерации' USING ERRCODE='42501';
    END IF;
    INSERT INTO lf_outbox_events(kind,aggregate_id,payload)
    VALUES ('listing.reviewed',p_listing,jsonb_build_object('approved',p_approve));
    PERFORM set_config('lf.actor_id', v_actor, true);
END $$;

-- UC-03, шаги 3–4. Допуск проверяет lf_claim_guard, заявку и диалог создаёт один вызов.
CREATE OR REPLACE FUNCTION lf_open_claim(p_listing bigint, p_claimant bigint, p_evidence text)
RETURNS bigint LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
DECLARE v_claim bigint;
        v_actor text := coalesce(current_setting('lf.actor_id', true), '');
BEGIN
    PERFORM set_config('lf.actor_id', p_claimant::text, true);
    INSERT INTO lf_claims(listing_id,claimant_id,evidence)
    VALUES (p_listing,p_claimant,p_evidence) RETURNING id INTO v_claim;
    INSERT INTO lf_conversations(claim_id) VALUES (v_claim);
    INSERT INTO lf_outbox_events(kind,aggregate_id,payload)
    VALUES ('claim.created',v_claim,jsonb_build_object('listing_id',p_listing));
    PERFORM set_config('lf.actor_id', v_actor, true);
    RETURN v_claim;
END $$;

CREATE OR REPLACE FUNCTION lf_complaint_guard()
RETURNS trigger LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
BEGIN
    IF TG_OP='UPDATE' AND OLD.state<>'pending' THEN
        RAISE EXCEPTION 'Решение по жалобе уже принято';
    END IF;
    IF NEW.state<>'pending' THEN
        PERFORM lf_assert_moderator(NEW.moderator_id);
        IF NEW.moderator_id IN (NEW.reporter_id,NEW.reported_user_id)
           OR EXISTS (SELECT 1 FROM lf_listings
                      WHERE id=NEW.listing_id AND author_id=NEW.moderator_id)
           OR EXISTS (SELECT 1 FROM lf_claims
                      WHERE listing_id=NEW.listing_id AND claimant_id=NEW.moderator_id) THEN
            RAISE EXCEPTION 'Жалобу рассматривает независимый модератор';
        END IF;
    END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE TRIGGER lf_complaint_guard
    BEFORE INSERT OR UPDATE ON lf_complaints FOR EACH ROW EXECUTE FUNCTION lf_complaint_guard();

-- UC-04, шаги 9–10 и A5. Решение, аудит и уведомление сохраняются вместе.
CREATE OR REPLACE PROCEDURE lf_review_complaint(p_complaint bigint, p_moderator bigint,
                                                p_resolved boolean, p_reason text)
LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
DECLARE v_reporter bigint;
BEGIN
    IF p_resolved IS NULL THEN
        RAISE EXCEPTION 'Укажите решение по жалобе';
    END IF;
    UPDATE lf_complaints
    SET state=CASE WHEN p_resolved THEN 'resolved' ELSE 'rejected' END,
        moderator_id=p_moderator, resolution=p_reason
    WHERE id=p_complaint AND state='pending'
    RETURNING reporter_id INTO v_reporter;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Жалоба отсутствует в очереди рассмотрения';
    END IF;
    INSERT INTO lf_audit_entries(actor_id,action,entity_table,entity_id,details)
    VALUES (p_moderator,'complaint.reviewed','lf_complaints',p_complaint,jsonb_build_object('reason',p_reason));
    INSERT INTO lf_notifications(user_id,kind,body)
    VALUES (v_reporter,'complaint.reviewed','Жалоба №'||p_complaint||': '||p_reason);
END $$;
