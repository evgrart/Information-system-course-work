\set ON_ERROR_STOP on
\if :{?schema}
\else
  \set schema s465826
\endif
BEGIN;
SET LOCAL search_path TO :"schema", pg_catalog;

-- 10 000 карточек. Большинство архивные, искомый текст есть в десяти публикациях.
INSERT INTO lf_listings(author_id,category_id,location_id,kind,title,description,event_at,state,moderator_id,moderated_at)
SELECT 3, 1+i%4, 1+i%2, 'found',
       CASE WHEN i%1000=0 THEN 'термос' ELSE 'Предмет '||i END,
       'Учебное объявление', statement_timestamp()-i*interval '1 minute',
       CASE WHEN i%997=0 THEN 'pending' WHEN i%5=0 THEN 'published' ELSE 'archived' END,
       1, statement_timestamp()
FROM generate_series(1,10000) AS s(i);

INSERT INTO lf_complaints(reporter_id,listing_id,reason,state,moderator_id,resolution)
SELECT 4,5,'Учебная жалоба '||i,'resolved',1,'Рассмотрена'
FROM generate_series(1,2000) AS s(i);
INSERT INTO lf_complaints(reporter_id,listing_id,reason)
SELECT 4,1,'Открытая жалоба '||i FROM generate_series(1,10) AS s(i);

DO $$
BEGIN
    FOR i IN 1..400 LOOP
        PERFORM lf_place_bid(1,4,1100+i*100,md5('explain-bid-'||i)::uuid);
    END LOOP;
END $$;

ANALYZE lf_listings;
ANALYZE lf_complaints;
ANALYZE lf_bids;
SELECT gin_clean_pending_list('lf_listing_text_idx'::regclass);

\echo UC-01. Действующая подписка по пользователю (малый набор)
EXPLAIN (ANALYZE, BUFFERS) SELECT 1 FROM lf_subscriptions
 WHERE user_id=4 AND starts_at<=statement_timestamp() AND ends_at>statement_timestamp() LIMIT 1;

\echo UC-02. Очередь модерации
EXPLAIN (ANALYZE, BUFFERS) SELECT id,title FROM lf_listings WHERE state='pending' ORDER BY id;

\echo UC-03. Полнотекстовый запрос каталога
EXPLAIN (ANALYZE, BUFFERS) SELECT id,title,kind,event_at,location_id FROM lf_listings
 WHERE state='published' AND search_vector @@ plainto_tsquery('russian','термос')
 ORDER BY id DESC LIMIT 20;

\echo UC-03. Место и период
EXPLAIN (ANALYZE, BUFFERS) SELECT id,title,kind,event_at,location_id FROM lf_listings
 WHERE state='published' AND location_id=1 AND event_at>=statement_timestamp()-interval '2 hours'
 ORDER BY id DESC LIMIT 20;

\echo UC-03. Тип, категория и период
EXPLAIN (ANALYZE, BUFFERS) SELECT id,title,kind,event_at,location_id FROM lf_listings
 WHERE state='published' AND kind='found' AND category_id=4
 AND event_at>=statement_timestamp()-interval '2 hours' ORDER BY id DESC LIMIT 20;

\echo UC-03. Следующая страница каталога
SELECT max(id)-1000 AS before_id FROM lf_listings \gset
EXPLAIN (ANALYZE, BUFFERS) SELECT id,title,kind,event_at,location_id FROM lf_listings
 WHERE state='published' AND id<:before_id ORDER BY id DESC LIMIT 20;

\echo UC-04. Открытые жалобы
EXPLAIN (ANALYZE, BUFFERS) SELECT id,listing_id,reported_user_id,reason,state FROM lf_complaints
 WHERE state='pending' ORDER BY id;

\echo UC-05. Выбор наибольшей ставки
EXPLAIN (ANALYZE, BUFFERS) SELECT id FROM lf_bids WHERE auction_id=1 ORDER BY amount DESC,id LIMIT 1;

DROP INDEX lf_listing_text_idx;
\echo UC-03. Тот же полнотекстовый запрос после удаления GIN
EXPLAIN (ANALYZE, BUFFERS) SELECT id,title,kind,event_at,location_id FROM lf_listings
 WHERE state='published' AND search_vector @@ plainto_tsquery('russian','термос')
 ORDER BY id DESC LIMIT 20;

ROLLBACK;
