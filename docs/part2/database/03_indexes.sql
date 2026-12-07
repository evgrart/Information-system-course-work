-- UC-01. Очередь проверки, отзыв сеансов, повторное письмо, подписка и заказы.
CREATE UNIQUE INDEX lf_verification_pending_uq ON lf_verifications(user_id) WHERE state='pending';
CREATE INDEX lf_verification_queue_idx ON lf_verifications(id) WHERE state='pending';
CREATE INDEX lf_refresh_user_idx ON lf_refresh_tokens(user_id) WHERE revoked_at IS NULL;
CREATE INDEX lf_verification_token_user_idx ON lf_verification_tokens(user_id,purpose,created_at);
CREATE INDEX lf_subscription_access_idx ON lf_subscriptions(user_id,ends_at DESC);
CREATE INDEX lf_payment_user_idx ON lf_payment_orders(user_id,id DESC);

-- UC-02. Карточки автора и очередь модерации.
CREATE INDEX lf_listing_author_idx ON lf_listings(author_id,id DESC);
CREATE INDEX lf_listing_moderation_idx ON lf_listings(id) WHERE state='pending';

-- UC-03. Поиск по публикациям, один резерв, заявки и закрытый диалог.
CREATE INDEX lf_listing_search_idx ON lf_listings(kind,category_id,event_at) WHERE state='published';
CREATE INDEX lf_listing_place_idx ON lf_listings(location_id,event_at) WHERE state='published';
CREATE INDEX lf_listing_feed_idx ON lf_listings(id DESC) WHERE state='published';
CREATE INDEX lf_listing_text_idx ON lf_listings USING gin(search_vector) WHERE state='published';
CREATE UNIQUE INDEX lf_claim_reserve_uq ON lf_claims(listing_id) WHERE state='accepted';
CREATE UNIQUE INDEX lf_claim_open_uq ON lf_claims(listing_id,claimant_id) WHERE state IN ('pending','accepted');
CREATE INDEX lf_claim_listing_idx ON lf_claims(listing_id,state);
CREATE INDEX lf_message_history_idx ON lf_messages(conversation_id,id);
CREATE INDEX lf_message_sender_idx ON lf_messages(sender_id,sent_at);

-- UC-04. Очередь и история жалоб, проверка открытого спора по объявлению.
CREATE INDEX lf_complaint_queue_idx ON lf_complaints(id) WHERE state='pending';
CREATE INDEX lf_complaint_reporter_idx ON lf_complaints(reporter_id,id DESC);
CREATE INDEX lf_complaint_listing_idx ON lf_complaints(listing_id) WHERE state='pending' AND listing_id IS NOT NULL;

-- UC-05. Список допусков продавца, один аукцион, срок и победитель.
CREATE INDEX lf_permission_applicant_idx ON lf_auction_permissions(applicant_id,id DESC);
CREATE UNIQUE INDEX lf_auction_open_uq ON lf_auctions(listing_id) WHERE state IN ('scheduled','active','suspended');
CREATE INDEX lf_auction_due_idx ON lf_auctions(ends_at,id) WHERE state IN ('scheduled','active');
CREATE INDEX lf_bid_winner_idx ON lf_bids(auction_id,amount DESC,id);

-- Уведомления для всех прецедентов.
CREATE INDEX lf_notification_user_idx ON lf_notifications(user_id,id DESC);
CREATE INDEX lf_outbox_pending_idx ON lf_outbox_events(next_attempt_at,id) WHERE delivered_at IS NULL;
