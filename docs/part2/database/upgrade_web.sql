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
DROP INDEX IF EXISTS :"schema".lf_verification_queue_idx;
\ir 04_handover.sql
\ir 05_search.sql
\ir 06_use_cases.sql
\ir verification_guard.sql
\ir 07_integrity.sql
DROP TRIGGER IF EXISTS lf_verification_decision_immutable ON lf_verifications;
DROP TRIGGER IF EXISTS lf_transfer_confirmation_immutable ON lf_transfers;
SELECT lf_prepare_auction_handover(id) FROM lf_auctions WHERE state='finished' AND winner_bid_id IS NOT NULL;
INSERT INTO lf_conversations(claim_id)
SELECT c.id FROM lf_claims c
WHERE NOT EXISTS (SELECT 1 FROM lf_conversations d WHERE d.claim_id=c.id)
ON CONFLICT (claim_id) DO NOTHING;
-- Очередь выдаётся по id. В уже установленной схеме меняем только старое определение.
DO $$ BEGIN
 IF pg_get_indexdef(to_regclass('lf_outbox_pending_idx'),1,false) IS DISTINCT FROM 'id' THEN
   DROP INDEX IF EXISTS lf_outbox_pending_idx;
   CREATE INDEX lf_outbox_pending_idx ON lf_outbox_events(id) WHERE delivered_at IS NULL;
 END IF;
END $$;
COMMIT;
