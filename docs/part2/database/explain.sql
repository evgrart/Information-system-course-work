\set ON_ERROR_STOP on
\if :{?schema}
\else
  \set schema s465826
\endif
BEGIN;
SET LOCAL search_path TO :"schema", pg_catalog;
\ir explain_data.sql
SET CONSTRAINTS ALL IMMEDIATE;

ANALYZE lf_users;
ANALYZE lf_verifications;
ANALYZE lf_refresh_tokens;
ANALYZE lf_verification_tokens;
ANALYZE lf_subscriptions;
ANALYZE lf_payment_orders;
ANALYZE lf_listings;
ANALYZE lf_locations;
ANALYZE lf_claims;
ANALYZE lf_conversations;
ANALYZE lf_messages;
ANALYZE lf_complaints;
ANALYZE lf_auction_permissions;
ANALYZE lf_auctions;
ANALYZE lf_bids;
ANALYZE lf_notifications;
ANALYZE lf_outbox_events;
SELECT gin_clean_pending_list('lf_listing_text_idx'::regclass);

-- Один набор параметров для обеих версий каждого запроса.
SELECT u.id AS bench_user,
       (SELECT id FROM bench_locations WHERE n=46) AS bench_place,
       (SELECT max(id)-30000 FROM lf_listings) AS bench_cursor,
       (SELECT d.id FROM lf_conversations d JOIN lf_claims c ON c.id=d.claim_id
        JOIN bench_findings f ON f.id=c.listing_id WHERE f.n=2501 ORDER BY d.id LIMIT 1) AS bench_dialog,
       (SELECT id FROM bench_findings WHERE n=499) AS bench_disputed,
       (SELECT applicant_id FROM lf_auction_permissions WHERE evidence_object_key LIKE 'bench/permit/%'
        ORDER BY id LIMIT 1) AS bench_seller
FROM bench_members u WHERE u.n=13 \gset

CREATE TEMP TABLE bench_queries(
    n integer GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    uc text NOT NULL,
    operation text NOT NULL,
    index_name text NOT NULL UNIQUE,
    query text NOT NULL
);
-- Запросы повторяют выборки приложения и PL/pgSQL. Для операций записи
-- измеряем поиск строк по тому же условию, чтобы обе выборки были на одних данных.
INSERT INTO bench_queries(uc,operation,index_name,query) VALUES
('UC-01','Очередь проверки профилей','lf_verification_queue_idx',$q$
 SELECT v.id,v.state,v.reason,u.id AS user_id,u.display_name,u.email_confirmed_at
 FROM lf_verifications v JOIN lf_users u ON u.id=v.user_id
 WHERE v.state='pending' ORDER BY v.id$q$),
('UC-01','Сеансы для отзыва','lf_refresh_user_idx',format($q$
 SELECT id FROM lf_refresh_tokens WHERE user_id=%s AND revoked_at IS NULL$q$,:bench_user)),
('UC-01','Повторное письмо','lf_verification_token_user_idx',format($q$
 SELECT EXISTS (SELECT 1 FROM lf_verification_tokens WHERE user_id=%s
 AND purpose='email_confirm' AND created_at>transaction_timestamp()-interval '1 minute')$q$,:bench_user)),
('UC-01','Действующая подписка','lf_subscription_access_idx',format($q$
 SELECT EXISTS (SELECT 1 FROM lf_subscriptions WHERE user_id=%s
 AND starts_at<=transaction_timestamp() AND ends_at>transaction_timestamp())$q$,:bench_user)),
('UC-01','Заказы в кабинете','lf_payment_user_idx',format($q$
 SELECT o.id,o.state,o.amount,o.created_at,t.title FROM lf_payment_orders o
 JOIN lf_tariffs t ON t.id=o.tariff_id WHERE o.user_id=%s ORDER BY o.id DESC$q$,:bench_user)),
('UC-02','Объявления автора','lf_listing_author_idx',format($q$
 SELECT id,title,kind,state,event_at,created_at FROM lf_listings WHERE author_id=%s ORDER BY id DESC$q$,:bench_user)),
('UC-02','Очередь модерации','lf_listing_moderation_idx',$q$
 SELECT l.id,l.title,l.description,l.kind,l.event_at,l.official_reported_at,l.custodian_org_id,
        u.display_name,c.name AS category,p.description AS place
 FROM lf_listings l JOIN lf_users u ON u.id=l.author_id
 JOIN lf_categories c ON c.id=l.category_id JOIN lf_locations p ON p.id=l.location_id
 WHERE l.state='pending' ORDER BY l.id$q$),
('UC-03','Тип, категория и период','lf_listing_search_idx',$q$
 SELECT id,title,kind,event_at,location_id FROM lf_listings
 WHERE state='published' AND kind='found' AND category_id=4
 AND event_at BETWEEN transaction_timestamp()-interval '120 days' AND transaction_timestamp()-interval '119 days'
 ORDER BY id DESC LIMIT 20$q$),
('UC-03','Место и период','lf_listing_place_idx',format($q$
 SELECT id,title,kind,event_at,location_id FROM lf_listings
 WHERE state='published' AND location_id=%s
 AND event_at BETWEEN transaction_timestamp()-interval '130 days' AND transaction_timestamp()-interval '110 days'
 ORDER BY id DESC LIMIT 20$q$,:bench_place)),
('UC-03','Страница каталога','lf_listing_feed_idx',format($q$
 SELECT id,title,kind,event_at,location_id FROM lf_listings
 WHERE state='published' AND id<%s ORDER BY id DESC LIMIT 20$q$,:bench_cursor)),
('UC-03','Поиск слова «термос»','lf_listing_text_idx',$q$
 SELECT id,title,kind,event_at,location_id FROM lf_listings
 WHERE state='published' AND search_vector @@ plainto_tsquery('russian','термос')
 ORDER BY id DESC LIMIT 20$q$),
('UC-03','Получатель уведомления о возврате','lf_claim_listing_idx',$q$
 SELECT claimant_id FROM lf_claims WHERE listing_id=7 AND state IN ('accepted','fulfilled')$q$),
('UC-03','Сообщения диалога','lf_message_history_idx',format($q$
 SELECT id,sender_id,body,sent_at FROM lf_messages WHERE conversation_id=%s ORDER BY id$q$,:bench_dialog)),
('UC-03','Лимит сообщений за минуту','lf_message_sender_idx',format($q$
 SELECT count(*)>=30 FROM lf_messages WHERE sender_id=%s
 AND sent_at>transaction_timestamp()-interval '1 minute'$q$,:bench_user)),
('UC-04','Очередь открытых жалоб','lf_complaint_queue_idx',$q$
 SELECT id,listing_id,reported_user_id,reason,state FROM lf_complaints WHERE state='pending' ORDER BY id$q$),
('UC-04','Жалобы пользователя','lf_complaint_reporter_idx',format($q$
 SELECT id,listing_id,reported_user_id,reason,state,resolution,created_at FROM lf_complaints
 WHERE reporter_id=%s ORDER BY id DESC$q$,:bench_user)),
('UC-04','Открытый спор по находке','lf_complaint_listing_idx',format($q$
 SELECT EXISTS (SELECT 1 FROM lf_complaints WHERE listing_id=%s AND state='pending')$q$,:bench_disputed)),
('UC-05','Допуски продавца','lf_permission_applicant_idx',format($q$
 SELECT p.id,p.listing_id,p.basis,p.state,p.reason,l.title FROM lf_auction_permissions p
 JOIN lf_listings l ON l.id=p.listing_id WHERE p.applicant_id=%s ORDER BY p.id DESC$q$,:bench_seller)),
('UC-05','Торги к завершению','lf_auction_due_idx',$q$
 SELECT id FROM lf_auctions WHERE state IN ('scheduled','active')
 AND ends_at<=transaction_timestamp()+interval '2 days' ORDER BY ends_at,id LIMIT 100$q$),
('UC-05','Победившая ставка','lf_bid_winner_idx',$q$
 SELECT id FROM lf_bids WHERE auction_id=1 ORDER BY amount DESC,id LIMIT 1$q$),
('UC-01–05','Последние уведомления','lf_notification_user_idx',format($q$
 SELECT id,kind,body,read_at,created_at FROM lf_notifications
 WHERE user_id=%s ORDER BY id DESC LIMIT 100$q$,:bench_user)),
('UC-01–05','Очередь отправки уведомлений','lf_outbox_pending_idx',$q$
 SELECT id,kind,aggregate_id,payload::text FROM lf_outbox_events WHERE delivered_at IS NULL
 AND next_attempt_at<=transaction_timestamp() ORDER BY id FOR UPDATE SKIP LOCKED LIMIT 20$q$);

CREATE TEMP TABLE bench_runs(
    n integer NOT NULL,
    with_index boolean NOT NULL,
    sample integer NOT NULL,
    plan jsonb NOT NULL
);

CREATE FUNCTION pg_temp.capture_plan(p_n integer,p_with_index boolean,p_query text) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE v_plan jsonb;
BEGIN
    -- Три прогрева и 21 замер времени выполнения на стороне PostgreSQL.
    FOR run IN -2..21 LOOP
        EXECUTE 'EXPLAIN (ANALYZE, BUFFERS, TIMING OFF, FORMAT JSON) '||p_query INTO v_plan;
        IF run>0 THEN
            INSERT INTO bench_runs VALUES (p_n,p_with_index,run,v_plan->0);
        END IF;
    END LOOP;
END $$;

DO $$
DECLARE comparison record; definition text; result_query text; with_hash text; without_hash text;
BEGIN
    FOR comparison IN SELECT * FROM bench_queries ORDER BY n LOOP
        definition:=pg_get_indexdef(to_regclass(comparison.index_name));
        IF definition IS NULL THEN RAISE EXCEPTION 'Индекс % отсутствует',comparison.index_name; END IF;
        result_query:='SELECT md5(coalesce(jsonb_agg(to_jsonb(row_data) ORDER BY to_jsonb(row_data))::text,''[]'')) FROM ('
                      ||comparison.query||') AS row_data';
        EXECUTE result_query INTO with_hash;
        PERFORM pg_temp.capture_plan(comparison.n,true,comparison.query);
        EXECUTE format('DROP INDEX %I',comparison.index_name);
        PERFORM pg_temp.capture_plan(comparison.n,false,comparison.query);
        EXECUTE result_query INTO without_hash;
        IF with_hash IS DISTINCT FROM without_hash THEN
            RAISE EXCEPTION 'Результаты запроса различаются для %',comparison.index_name;
        END IF;
        EXECUTE definition;
    END LOOP;
END $$;

\pset format csv
\echo DATASET
SELECT 'PostgreSQL' AS item,current_setting('server_version') AS value
UNION ALL SELECT 'shared_buffers',current_setting('shared_buffers')
UNION ALL SELECT 'users',count(*)::text FROM lf_users
UNION ALL SELECT 'verifications',count(*)::text FROM lf_verifications
UNION ALL SELECT 'sessions',count(*)::text FROM lf_refresh_tokens
UNION ALL SELECT 'verification_tokens',count(*)::text FROM lf_verification_tokens
UNION ALL SELECT 'orders',count(*)::text FROM lf_payment_orders
UNION ALL SELECT 'subscriptions',count(*)::text FROM lf_subscriptions
UNION ALL SELECT 'listings',count(*)::text FROM lf_listings
UNION ALL SELECT 'published_listings',count(*)::text FROM lf_listings WHERE state='published'
UNION ALL SELECT 'claims',count(*)::text FROM lf_claims
UNION ALL SELECT 'messages',count(*)::text FROM lf_messages
UNION ALL SELECT 'complaints',count(*)::text FROM lf_complaints
UNION ALL SELECT 'pending_complaints',count(*)::text FROM lf_complaints WHERE state='pending'
UNION ALL SELECT 'permissions',count(*)::text FROM lf_auction_permissions
UNION ALL SELECT 'auctions',count(*)::text FROM lf_auctions
UNION ALL SELECT 'bids',count(*)::text FROM lf_bids
UNION ALL SELECT 'notifications',count(*)::text FROM lf_notifications
UNION ALL SELECT 'outbox',count(*)::text FROM lf_outbox_events;

-- Средний по порядку замер в каждой серии даёт медиану и соответствующий план.
CREATE TEMP VIEW bench_medians AS
SELECT n,with_index,plan FROM (
    SELECT n,with_index,plan,
           row_number() OVER (PARTITION BY n,with_index ORDER BY (plan->>'Execution Time')::numeric,sample) AS rn
    FROM bench_runs
) ranked WHERE rn=11;

\echo MEDIANS_MS
SELECT q.n,q.uc,q.operation,q.index_name,
       (w.plan->>'Execution Time')::numeric AS with_index_ms,
       (b.plan->>'Execution Time')::numeric AS without_index_ms,
       round((b.plan->>'Execution Time')::numeric/nullif((w.plan->>'Execution Time')::numeric,0),2) AS speedup,
       jsonb_path_exists(w.plan,'$.**."Index Name" ? (@ == $index)',jsonb_build_object('index',q.index_name)) AS used
FROM bench_queries q
JOIN bench_medians w ON w.n=q.n AND w.with_index
JOIN bench_medians b ON b.n=q.n AND NOT b.with_index
ORDER BY q.n;

\pset format unaligned
\pset tuples_only on
\echo REPRESENTATIVE_PLANS
SELECT q.n||' '||q.index_name||CASE WHEN m.with_index THEN ' WITH INDEX' ELSE ' WITHOUT INDEX' END
       ||chr(10)||jsonb_pretty(m.plan)
FROM bench_medians m JOIN bench_queries q USING (n)
ORDER BY q.n,m.with_index DESC;

ROLLBACK;
