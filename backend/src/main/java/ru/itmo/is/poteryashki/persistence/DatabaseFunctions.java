package ru.itmo.is.poteryashki.persistence;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/** Gateway to the canonical functions and procedures of stage 2. */
@Repository
@RequiredArgsConstructor
public class DatabaseFunctions {
    private final JdbcTemplate jdbc;
    private final SqlNames names;
    private final EntityManager entities;

    public void assertUser(long user, boolean subscription) {
        jdbc.query(names.sql("select lf_assert_user(?,?)"), rows -> { }, user, subscription);
    }

    public void assertModerator(long user) {
        jdbc.query(names.sql("select lf_assert_moderator(?)"), rows -> { }, user);
    }

    public long consumeToken(String hash, String purpose) {
        return requiredId("select lf_consume_token(?,?)", hash, purpose);
    }

    public long activateSubscription(long order, String event, BigDecimal amount, String currency) {
        return requiredId("select lf_activate_subscription(?,?,?,?::char(3))", order, event, amount, currency);
    }

    public void reviewListing(long listing, long moderator, boolean approve) {
        withAccessCheck(() -> {
            mutation("select lf_review_listing(?,?,?)", listing, moderator, approve);
            return null;
        });
    }

    public long openClaim(long listing, long claimant, String evidence) {
        return withAccessCheck(() -> requiredId("select lf_open_claim(?,?,?)", listing, claimant, evidence));
    }

    public void reviewComplaint(long complaint, long moderator, boolean resolved, String reason) {
        procedure("call lf_review_complaint(?,?,?,?)", complaint, moderator, resolved, reason);
    }

    public long reserve(long claim, long finder) {
        return requiredId("select lf_reserve_found(?,?)", claim, finder);
    }

    public boolean confirm(long transfer, long actor) {
        return Boolean.TRUE.equals(scalar("select lf_confirm_transfer(?,?)", Boolean.class, transfer, actor));
    }

    public void resolveReturn(long transfer, long moderator, String reason) {
        mutation("select lf_resolve_return(?,?,?)", transfer, moderator, reason);
    }

    public long bid(long auction, long bidder, BigDecimal amount, UUID key) {
        return requiredId("select lf_place_bid(?,?,?,?)", auction, bidder, amount, key);
    }

    public Long finalizeAuction(long auction) {
        return scalar("select lf_finalize_auction(?)", Long.class, auction);
    }

    public void closeDue(int limit) {
        procedure("call lf_close_due_auctions(?)", limit);
    }

    public List<Map<String,Object>> search(String text, String kind, Long category, Long location,
                                           OffsetDateTime from, OffsetDateTime to, Long before, int limit) {
        return jdbc.queryForList(names.sql("select * from lf_search_listings(?,?::varchar,?,?,?,?,?,?)"),
                text, kind, category, location, from, to, before, limit);
    }

    public List<Map<String,Object>> searchByState(String text, String kind, Long category, Long location,
                                                  OffsetDateTime from, OffsetDateTime to, Long before, int limit, String state) {
        return jdbc.queryForList(names.sql("select * from lf_search_listings_state(?,?::varchar,?,?,?,?,?,?,?::varchar)"),
                text, kind, category, location, from, to, before, limit, state);
    }

    private long requiredId(String sql, Object... args) {
        return Objects.requireNonNull(scalar(sql, Long.class, args), "PostgreSQL operation did not return an ID");
    }

    private <T> T scalar(String sql, Class<T> type, Object... args) {
        T result = jdbc.queryForObject(names.sql(sql), type, args);
        entities.clear();
        return result;
    }

    private void mutation(String sql, Object... args) {
        jdbc.query(names.sql(sql), rows -> { }, args);
        entities.clear();
    }

    private void procedure(String sql, Object... args) {
        jdbc.update(names.sql(sql), args);
        entities.clear();
    }

    private static <T> T withAccessCheck(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (DataAccessException failure) {
            if (failure.getMostSpecificCause() instanceof SQLException sql && "42501".equals(sql.getSQLState())) {
                throw new SecurityException("Operation is not permitted", failure);
            }
            throw failure;
        }
    }
}
