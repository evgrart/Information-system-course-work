\set ON_ERROR_STOP on
\pset pager off
\if :{?schema}
\else
  \set schema s465826
\endif

BEGIN READ ONLY;
SET LOCAL search_path TO :"schema", pg_catalog;

\echo 'Строки в таблицах проекта'
SELECT string_agg(
    format('SELECT %L AS table_name, count(*) AS rows FROM %I.%I',
           c.relname, n.nspname, c.relname),
    ' UNION ALL ' ORDER BY c.relname
) || ' ORDER BY table_name'
FROM pg_class c
JOIN pg_namespace n ON n.oid=c.relnamespace
WHERE n.nspname=:'schema' AND c.relkind='r' AND c.relname LIKE 'lf\_%' ESCAPE '\'
\gexec

\echo 'Пользовательские триггеры'
SELECT c.relname AS table_name, t.tgname AS trigger_name
FROM pg_trigger t
JOIN pg_class c ON c.oid=t.tgrelid
WHERE c.relnamespace=current_schema()::regnamespace
  AND c.relname LIKE 'lf\_%' ESCAPE '\' AND NOT t.tgisinternal
ORDER BY 1, 2;

\echo 'Функции и процедуры'
SELECT CASE p.prokind WHEN 'p' THEN 'PROCEDURE' ELSE 'FUNCTION' END AS kind,
       p.proname, pg_get_function_identity_arguments(p.oid) AS arguments
FROM pg_proc p
WHERE p.pronamespace=current_schema()::regnamespace AND p.proname LIKE 'lf\_%' ESCAPE '\'
ORDER BY 1, 2;

\echo 'Поиск опубликованных находок'
SELECT id, title, event_at
FROM lf_search_listings(p_kind => 'found', p_limit => 5);

\echo 'Максимальные ставки на аукционах'
SELECT a.id AS auction_id, l.title, a.state, b.amount AS best_bid
FROM lf_auctions a
JOIN lf_listings l ON l.id=a.listing_id
JOIN LATERAL (
    SELECT amount FROM lf_bids WHERE auction_id=a.id ORDER BY amount DESC,id LIMIT 1
) b ON true
WHERE a.state IN ('active','finished')
ORDER BY a.id DESC LIMIT 5;

\echo 'Фактический план выдачи каталога'
EXPLAIN (ANALYZE, BUFFERS)
SELECT id, title FROM lf_listings
WHERE state='published'
ORDER BY id DESC LIMIT 20;

COMMIT;
