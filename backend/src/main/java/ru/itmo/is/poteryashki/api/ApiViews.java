package ru.itmo.is.poteryashki.api;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;

final class ApiViews {
    private ApiViews() {}

    record Id(long id) {}
    record Confirmation(boolean completed) {}
    record AuctionResult(Long winnerBidId) {}

    record Account(long id, String email, String displayName, String state, Instant emailConfirmedAt,
                   Instant paidUntil, String verificationState) {
        static Account from(Map<String,Object> row) {
            return new Account(number(row, "id"), text(row, "email"), text(row, "display_name"),
                    text(row, "state"), time(row, "email_confirmed_at"), time(row, "paid_until"),
                    text(row, "verification_state"));
        }
    }

    record Listing(long id, String title, String kind, Instant eventAt, Long locationId) {
        static Listing from(Map<String,Object> row) {
            return new Listing(number(row, "id"), text(row, "title"), text(row, "kind"),
                    time(row, "event_at"), number(row, "location_id"));
        }
    }

    record Claim(long id, long listingId, String title, String state, String evidence, long claimantId,
                 long authorId, Long conversationId, Long transferId, Long auctionId,
                 Instant finderConfirmedAt, Instant ownerConfirmedAt, Instant completedAt) {
        static Claim from(Map<String,Object> row) {
            return new Claim(number(row, "id"), number(row, "listing_id"), text(row, "title"),
                    text(row, "state"), text(row, "evidence"), number(row, "claimant_id"),
                    number(row, "author_id"), number(row, "conversation_id"), number(row, "transfer_id"),
                    number(row, "auction_id"), time(row, "finder_confirmed_at"),
                    time(row, "owner_confirmed_at"), time(row, "completed_at"));
        }
    }

    record Message(long id, long senderId, String body, Instant sentAt) {
        static Message from(Map<String,Object> row) {
            return new Message(number(row, "id"), number(row, "sender_id"), text(row, "body"), time(row, "sent_at"));
        }
    }

    record Auction(long id, long listingId, long sellerId, String title, String description, String state,
                   Instant startsAt, Instant endsAt, BigDecimal startPrice, BigDecimal bidStep,
                   BigDecimal highestBid, long bidCount, Long winnerId) {
        static Auction from(Map<String,Object> row) {
            return new Auction(number(row, "id"), number(row, "listing_id"), number(row, "seller_id"),
                    text(row, "title"), text(row, "description"), text(row, "state"),
                    time(row, "starts_at"), time(row, "ends_at"), (BigDecimal) row.get("start_price"),
                    (BigDecimal) row.get("bid_step"), (BigDecimal) row.get("highest_bid"),
                    number(row, "bid_count"), number(row, "winner_id"));
        }
    }

    private static String text(Map<String,Object> row, String column) {
        return (String) row.get(column);
    }

    private static Long number(Map<String,Object> row, String column) {
        return row.get(column) instanceof Number number ? number.longValue() : null;
    }

    private static Instant time(Map<String,Object> row, String column) {
        Object value = row.get(column);
        if (value == null) return null;
        if (value instanceof Timestamp timestamp) return timestamp.toInstant();
        if (value instanceof OffsetDateTime offset) return offset.toInstant();
        if (value instanceof Instant instant) return instant;
        throw new IllegalStateException("Unexpected timestamp type for " + column);
    }
}
