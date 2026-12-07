-- Учебная история для замеров. Скрипт вызывается из explain.sql после seed.sql.
INSERT INTO lf_users(email,display_name,password_hash,email_confirmed_at)
SELECT 'index-bench-'||n||'@example.invalid','Участник '||n,'benchmark',transaction_timestamp()
FROM generate_series(1,8096) AS s(n);
CREATE TEMP TABLE bench_users AS
SELECT id,row_number() OVER (ORDER BY id) AS n FROM lf_users WHERE email LIKE 'index-bench-%@example.invalid';
CREATE TEMP VIEW bench_members AS SELECT id,n FROM bench_users WHERE n<=8000;

INSERT INTO lf_verifications(user_id) SELECT id FROM bench_users;
SELECT set_config('lf.actor_id','1',true);
UPDATE lf_verifications SET state='approved',reviewed_at=transaction_timestamp()
WHERE user_id IN (SELECT id FROM bench_members);
SELECT set_config('lf.actor_id','',true);

INSERT INTO lf_payment_orders(user_id,tariff_id,request_key,amount,duration_days,created_at)
SELECT u.id,1,md5('bench-order-'||u.id||'-'||s.n)::uuid,149,30,
       transaction_timestamp()+(s.n-4)*interval '30 days'-interval '10 days'
FROM bench_members u CROSS JOIN generate_series(1,4) AS s(n);
UPDATE lf_payment_orders SET state='paid',paid_at=created_at
WHERE user_id IN (SELECT id FROM bench_members);
-- Обновляем статистику после первой порции, чтобы проверки пересечений
-- не проходили всю растущую таблицу при каждой вставке.
ANALYZE lf_users;
ANALYZE lf_payment_orders;
DO $$
BEGIN
    FOR batch IN 0..7 LOOP
        INSERT INTO lf_subscriptions(user_id,payment_order_id,starts_at,ends_at)
        SELECT p.user_id,p.id,p.paid_at,p.paid_at+interval '30 days'
        FROM lf_payment_orders p JOIN bench_members u ON u.id=p.user_id
        WHERE u.n>batch*1000 AND u.n<=(batch+1)*1000;
        IF batch=0 THEN ANALYZE lf_subscriptions; END IF;
    END LOOP;
END $$;
ANALYZE lf_subscriptions;

INSERT INTO lf_refresh_tokens(user_id,token_hash,created_at,expires_at,revoked_at)
SELECT u.id,lpad(to_hex(u.id*10+s.n),64,'0'),transaction_timestamp()-interval '6 days',
       transaction_timestamp()+interval '1 day',
       CASE WHEN s.n<6 THEN transaction_timestamp()-interval '1 day' END
FROM bench_members u CROSS JOIN generate_series(1,6) AS s(n);
INSERT INTO lf_verification_tokens(user_id,purpose,token_hash,created_at,expires_at)
SELECT u.id,'email_confirm',lpad(to_hex(u.id*10+s.n),64,'0'),
       transaction_timestamp()-s.n*interval '1 day',transaction_timestamp()-s.n*interval '1 day'+interval '1 hour'
FROM bench_members u CROSS JOIN generate_series(1,6) AS s(n);
INSERT INTO lf_verification_tokens(user_id,purpose,token_hash,created_at,expires_at)
SELECT u.id,'email_confirm',lpad(to_hex(u.id*10+7),64,'0'),
       transaction_timestamp()-interval '15 seconds',transaction_timestamp()+interval '1 hour'
FROM bench_members u WHERE u.n=13;

INSERT INTO lf_locations(description)
SELECT 'Место для замера '||n FROM generate_series(1,121) AS s(n);
CREATE TEMP TABLE bench_locations AS
SELECT id,row_number() OVER (ORDER BY id) AS n FROM lf_locations WHERE description LIKE 'Место для замера %';

INSERT INTO lf_listings(author_id,category_id,location_id,kind,title,description,event_at,state,moderator_id,moderated_at)
SELECT u.id,1+(i*37/7)%4,p.id,CASE WHEN i%3=0 THEN 'lost' ELSE 'found' END,
       'Учебная карточка '||i,
       CASE WHEN i%733=0 THEN 'термос с синей крышкой' ELSE 'Вещь найдена возле остановки' END,
       transaction_timestamp()-i*interval '3 minutes',
       CASE WHEN i%359=0 THEN 'pending' WHEN i%5=0 THEN 'published' ELSE 'archived' END,
       1,transaction_timestamp()
FROM generate_series(1,80000) AS s(i)
JOIN bench_members u ON u.n=1+(i-1)%8000
JOIN bench_locations p ON p.n=1+(i-1)%121;
ANALYZE lf_listings;
CREATE TEMP TABLE bench_findings AS
SELECT l.id,l.author_id,row_number() OVER (ORDER BY l.id) AS n
FROM lf_listings l JOIN lf_categories c ON c.id=l.category_id
WHERE l.title LIKE 'Учебная карточка %' AND l.kind='found' AND l.state='published' AND c.auction_allowed;

-- Назначаем разные находки для возвратов и торгов.
INSERT INTO lf_claims(listing_id,claimant_id,evidence)
SELECT f.id,u.id,'Особая примета предмета'
FROM bench_findings f CROSS JOIN generate_series(1,3) AS s(i)
JOIN bench_members u ON u.n=1+(f.n+i*113)%8000
WHERE f.n>2500 AND u.id<>f.author_id;
INSERT INTO lf_conversations(claim_id)
SELECT c.id FROM lf_claims c JOIN bench_findings f ON f.id=c.listing_id;
ANALYZE lf_claims;
ANALYZE lf_conversations;
INSERT INTO lf_messages(conversation_id,sender_id,body,sent_at)
SELECT d.id,CASE WHEN i%2=0 THEN c.claimant_id ELSE f.author_id END,
       'Уточнение обстоятельств находки '||i,
       transaction_timestamp()-(i+f.n)*interval '1 hour'
FROM lf_conversations d JOIN lf_claims c ON c.id=d.claim_id
JOIN bench_findings f ON f.id=c.listing_id CROSS JOIN generate_series(1,6) AS s(i);

INSERT INTO lf_complaints(reporter_id,listing_id,reason,state,moderator_id,resolution)
SELECT u.id,l.id,'Запрос на проверку объявления','resolved',1,'Рассмотрена'
FROM (
    SELECT id,row_number() OVER (ORDER BY id) AS n FROM lf_listings WHERE title LIKE 'Учебная карточка %'
) l JOIN bench_members u ON u.n=1+(l.n-1)%8000
WHERE l.n<=40000;
INSERT INTO lf_complaints(reporter_id,listing_id,reason)
SELECT u.id,f.id,'Открытый запрос на проверку'
FROM bench_findings f JOIN bench_members u ON u.n=1+f.n%8000
WHERE f.n<=500;

INSERT INTO lf_auction_permissions(listing_id,applicant_id,basis,evidence_object_key,state,moderator_id,reviewed_at)
SELECT f.id,f.author_id,'other_title','bench/permit/'||f.id,'approved',1,clock_timestamp()
FROM bench_findings f WHERE f.n<=2500;
INSERT INTO lf_auctions(listing_id,seller_id,permission_id,starts_at,ends_at,start_price,bid_step,state)
SELECT p.listing_id,p.applicant_id,p.id,transaction_timestamp()-interval '1 hour',
       transaction_timestamp()+(1+p.id%23)*interval '1 day',100,10,'active'
FROM lf_auction_permissions p WHERE p.evidence_object_key LIKE 'bench/permit/%';
ANALYZE lf_auctions;
DO $$
BEGIN
    FOR batch IN 0..4 LOOP
        INSERT INTO lf_bids(auction_id,bidder_id,request_key,amount)
        SELECT a.id,4+i%2,md5('bench-auction-bid-'||a.id||'-'||i)::uuid,100+(i-1)*10
        FROM lf_auctions a CROSS JOIN generate_series(1,6) AS s(i)
        WHERE a.id<>1 AND a.id%5=batch ORDER BY a.id,i;
        IF batch=0 THEN ANALYZE lf_bids; END IF;
    END LOOP;
END $$;
INSERT INTO lf_bids(auction_id,bidder_id,request_key,amount)
SELECT 1,4+i%2,md5('bench-popular-bid-'||i)::uuid,1100+i*100
FROM generate_series(1,150) AS s(i) ORDER BY i;
UPDATE lf_auctions SET state='cancelled',closed_at=clock_timestamp()
WHERE id<>1 AND id%10<>0;

INSERT INTO lf_notifications(user_id,kind,body)
SELECT u.id,'listing.reviewed','Объявление проверено'
FROM bench_members u CROSS JOIN generate_series(1,6);
UPDATE lf_outbox_events SET delivered_at=transaction_timestamp() WHERE delivered_at IS NULL;
INSERT INTO lf_outbox_events(kind,aggregate_id,payload,next_attempt_at,delivered_at)
SELECT 'listing.reviewed',l.id,jsonb_build_object('approved',true),transaction_timestamp()-interval '1 day',
       CASE WHEN row_number() OVER (ORDER BY l.id)%151<>0 THEN transaction_timestamp()-interval '1 hour' END
FROM lf_listings l WHERE l.title LIKE 'Учебная карточка %';
