-- Загружается из generate_faker.py внутри одной транзакции.
SELECT pg_advisory_xact_lock(hashtextextended(current_schema() || ':poteryashki:faker', 0));
SELECT NOT EXISTS (
    SELECT FROM lf_users WHERE email=:'faker_batch' || '+1@example.invalid'
) AS faker_load \gset
\if :faker_load
SELECT u.id AS faker_moderator, t.id AS faker_tariff, t.amount, t.duration_days
FROM lf_users u
CROSS JOIN LATERAL (SELECT id, amount, duration_days FROM lf_tariffs WHERE active ORDER BY id LIMIT 1) t
WHERE u.email='moderator@example.invalid'
\gset

INSERT INTO lf_users(email, display_name, password_hash, email_confirmed_at, created_at)
SELECT :'faker_batch' || '+' || n || '@example.invalid', display_name, '!',
       transaction_timestamp()-interval '560 days', transaction_timestamp()-interval '565 days'
FROM faker_people ORDER BY n;

CREATE TEMP TABLE faker_users ON COMMIT DROP AS
SELECT p.n, u.id, p.member
FROM faker_people p JOIN lf_users u ON u.email=:'faker_batch' || '+' || p.n || '@example.invalid';
CREATE UNIQUE INDEX ON faker_users(n);

INSERT INTO lf_user_roles(user_id, role_code) SELECT id, 'user' FROM faker_users;
INSERT INTO lf_verifications(user_id, created_at)
SELECT id, transaction_timestamp()-interval '559 days' FROM faker_users;
SELECT set_config('lf.actor_id', :'faker_moderator', true);
UPDATE lf_verifications v SET state='approved', reviewed_at=transaction_timestamp()-interval '558 days'
FROM faker_users u WHERE v.user_id=u.id AND (u.member OR u.n%5<>0);
SELECT set_config('lf.actor_id', '', true);

INSERT INTO lf_payment_orders(user_id, tariff_id, request_key, amount, duration_days, created_at)
SELECT u.id, :faker_tariff, md5(:'faker_batch' || ':order:' || u.n || ':' || period.n)::uuid,
       :amount, :duration_days,
       transaction_timestamp() - (:duration_days * period.n + :duration_days / 3) * interval '1 day'
FROM faker_users u CROSS JOIN generate_series(0, 1) AS period(n)
WHERE u.member;
UPDATE lf_payment_orders p SET state='paid', paid_at=created_at
FROM faker_users u WHERE p.user_id=u.id;
INSERT INTO lf_payment_events(provider_event_id, order_id, amount, currency, received_at)
SELECT :'faker_batch' || '-' || p.id, p.id, p.amount, p.currency, p.paid_at
FROM lf_payment_orders p JOIN faker_users u ON p.user_id=u.id;

-- Небольшая первая порция даёт планировщику статистику для проверок подписок.
INSERT INTO lf_subscriptions(user_id, payment_order_id, starts_at, ends_at)
SELECT p.user_id, p.id, p.paid_at, p.paid_at + p.duration_days * interval '1 day'
FROM lf_payment_orders p JOIN faker_users u ON p.user_id=u.id WHERE u.n<=500;
ANALYZE lf_subscriptions;
INSERT INTO lf_subscriptions(user_id, payment_order_id, starts_at, ends_at)
SELECT p.user_id, p.id, p.paid_at, p.paid_at + p.duration_days * interval '1 day'
FROM lf_payment_orders p JOIN faker_users u ON p.user_id=u.id WHERE u.n>500;
ANALYZE lf_subscriptions;
ANALYZE lf_users;

UPDATE faker_places SET id=nextval(pg_get_serial_sequence('lf_locations','id'));
INSERT INTO lf_locations(id, description) SELECT id, description FROM faker_places;
UPDATE faker_listings SET id=nextval(pg_get_serial_sequence('lf_listings','id'));
INSERT INTO lf_listings(id, author_id, category_id, location_id, kind, title, description,
                        event_at, created_at, state, moderator_id, moderated_at)
SELECT s.id, u.id, c.id, p.id, s.kind, s.title, s.description,
       t.event_at, t.event_at+interval '10 minutes', s.state,
       CASE WHEN s.state IN ('published','archived','rejected') THEN :faker_moderator END,
       CASE WHEN s.state IN ('published','archived','rejected') THEN t.event_at+interval '20 minutes' END
FROM faker_listings s
JOIN faker_users u ON u.n=s.author
JOIN faker_places p ON p.n=s.place
JOIN lf_categories c ON c.name=s.category
CROSS JOIN LATERAL (SELECT transaction_timestamp()-s.age*interval '1 second' AS event_at) t;

-- Подача заявки и торги используют разные находки.
CREATE TEMP TABLE faker_findings ON COMMIT DROP AS
SELECT l.id, l.author_id, s.n, l.created_at, s.n%8=0 AND c.auction_allowed AS for_auction,
       m.id AS claimant_id
FROM faker_listings s
JOIN lf_listings l ON l.id=s.id
JOIN lf_categories c ON c.id=l.category_id
CROSS JOIN (SELECT count(*) AS active FROM faker_people WHERE member) users
JOIN faker_users m ON m.n=(s.author + s.n%(users.active-1)) % users.active + 1
WHERE l.kind='found' AND l.state='published';

INSERT INTO lf_claims(listing_id, claimant_id, evidence, created_at)
SELECT f.id, f.claimant_id,
       (ARRAY['Могу назвать маркировку внутри чехла.',
              'Могу уточнить время и место пропажи.',
              'Могу показать фото вещи с отличительной отметкой.'])[1+f.n%3],
       f.created_at+interval '15 minutes'
FROM faker_findings f WHERE NOT f.for_auction;
CREATE TEMP TABLE faker_claims ON COMMIT DROP AS
SELECT c.id, c.created_at, f.n, f.author_id, f.claimant_id
FROM faker_findings f JOIN lf_claims c ON c.listing_id=f.id WHERE NOT f.for_auction;
INSERT INTO lf_conversations(claim_id, created_at) SELECT id, created_at FROM faker_claims;
ANALYZE lf_listings;
ANALYZE lf_claims;
ANALYZE lf_conversations;

INSERT INTO lf_messages(conversation_id, sender_id, body, sent_at)
SELECT d.id, CASE WHEN m.n%2=1 THEN c.claimant_id ELSE c.author_id END,
       CASE WHEN m.n=3 AND c.n%2=0 THEN 'Есть фото до пропажи, сверим при встрече.'
            ELSE (ARRAY['Здравствуйте! Похоже, я потерял эту вещь.',
                        'Добрый день! Уточните, пожалуйста, особую примету.',
                        'Могу назвать примету, которой нет в объявлении.',
                        'Спасибо, описание совпадает. Когда удобно встретиться?',
                        'Могу сегодня вечером у указанного места.',
                        'Договорились, напишу, когда подойду.'])[m.n] END,
       c.created_at+m.n*interval '2 minutes'
FROM faker_claims c JOIN lf_conversations d ON d.claim_id=c.id
CROSS JOIN LATERAL generate_series(1, 3+c.n%4) AS m(n);

CREATE TEMP TABLE faker_transfers ON COMMIT DROP AS
SELECT n, author_id, claimant_id, lf_reserve_found(id, author_id) AS id
FROM faker_claims WHERE n%17=0;
SELECT count(lf_confirm_transfer(id, author_id)) AS finder_confirmations FROM faker_transfers WHERE n%2=0;
SELECT count(lf_confirm_transfer(id, claimant_id)) AS completed_returns FROM faker_transfers WHERE n%2=0;

INSERT INTO lf_auction_permissions(listing_id, applicant_id, basis, evidence_object_key, state, moderator_id, reviewed_at)
SELECT id, author_id, 'other_title', :'faker_batch' || '/permission/' || id,
       'approved', :faker_moderator, clock_timestamp()
FROM faker_findings WHERE for_auction;
INSERT INTO lf_auctions(listing_id, seller_id, permission_id, starts_at, ends_at, start_price, bid_step, state)
SELECT f.id, f.author_id, p.id, transaction_timestamp()-interval '1 hour',
       transaction_timestamp()+(1+f.n%21)*interval '1 day', 250+50*(f.n%65), 50, 'active'
FROM faker_findings f JOIN lf_auction_permissions p ON p.listing_id=f.id WHERE f.for_auction;
ANALYZE lf_auctions;
INSERT INTO lf_bids(auction_id, bidder_id, request_key, amount)
SELECT a.id, CASE WHEN step.n%2=0 AND b.id<>a.seller_id THEN b.id ELSE f.claimant_id END,
       md5(:'faker_batch' || ':bid:' || a.id || ':' || step.n)::uuid,
       a.start_price+(step.n-1)*a.bid_step
FROM lf_auctions a JOIN faker_findings f ON f.id=a.listing_id
JOIN faker_users b ON b.n=1+(f.n%2)
CROSS JOIN LATERAL generate_series(1, 3+f.n%5) AS step(n)
ORDER BY a.id, step.n;

INSERT INTO lf_complaints(reporter_id, listing_id, reason, state, moderator_id, resolution)
SELECT reporter.id, s.id,
       (ARRAY['Возможно, в каталоге есть дубликат.',
              'Прошу проверить корректность категории.',
              'Не совпадает отмеченное место события.'])[1+(s.n/13)%3],
       CASE WHEN (s.n/13)%5=0 THEN 'pending' ELSE 'resolved' END,
       CASE WHEN (s.n/13)%5<>0 THEN :faker_moderator END,
       CASE WHEN (s.n/13)%5<>0 THEN 'Модератор сверил сведения с карточкой.' END
FROM faker_listings s
JOIN faker_users reporter ON reporter.n=1+(s.n/13)%(SELECT count(*) FROM faker_users WHERE member)
WHERE s.n%13=0 AND s.state IN ('published','archived');

INSERT INTO lf_notifications(user_id, kind, body, read_at)
SELECT id, 'subscription', 'Подписка на сервис активирована',
       CASE WHEN n%5<>0 THEN transaction_timestamp() END
FROM faker_users WHERE member;

SET CONSTRAINTS ALL IMMEDIATE;
ANALYZE lf_listings;
ANALYZE lf_messages;
ANALYZE lf_complaints;
ANALYZE lf_bids;
\else
\echo 'Этот набор уже загружен. Укажите другое имя через --batch для добавления нового набора.'
\endif
