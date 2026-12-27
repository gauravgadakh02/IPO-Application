package in.ipolab;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static in.ipolab.Models.*;
import static in.ipolab.IssueCatalog.*;

@Service
@Transactional
public class LabService {
    private final JdbcTemplate db;
    public LabService(JdbcTemplate db) { this.db = db; }

    public UUID newDesk() {
        UUID id = UUID.randomUUID();
        db.update("INSERT INTO desk(id) VALUES (?)", id);
        return id;
    }

    public Desk read(UUID deskId) { return load(deskId).view(); }

    public Desk apply(UUID deskId, String key, Form form) {
        checkKey(key);
        require(form != null, "Application details are required.");
        Book book = load(deskId);
        Command command = Command.of(Action.APPLY);
        if (book.replay(key, new Request(null, form, command))) return book.view();
        validate(form);
        if (book.bids.values().stream().anyMatch(b -> b.form.symbol().equals(form.symbol()))) {
            throw new Conflict("One application per issue in this sandbox. Start a new demo to replay the issue.");
        }
        UUID id = UUID.randomUUID();
        db.update("""
            INSERT INTO application_form(application_id, desk_id, symbol, route, lots, limit_paise)
            VALUES (?, ?, ?, ?, ?, ?)
            """, id, deskId, form.symbol(), form.route().name(), form.lots(), form.limitPaise());
        Bid bid = new Bid(id, form);
        book.record(bid, key, command, Instant.now());
        append(deskId, id, key, command);
        return load(deskId).view();
    }

    public Desk change(UUID deskId, UUID id, String key, Command command) {
        checkKey(key);
        require(command != null && command.action() != null && command.action() != Action.APPLY, "Choose a valid event.");
        Book book = load(deskId);
        Bid bid = book.bids.get(id);
        if (bid == null) throw new Missing();
        if (book.replay(key, new Request(id, null, command))) return book.view();
        book.record(bid, key, command, Instant.now());
        append(deskId, id, key, command);
        return load(deskId).view();
    }

    private static void checkKey(String key) {
        require(key != null && key.matches("[A-Za-z0-9_-]{1,80}"), "Supply a valid Idempotency-Key header.");
    }

    private void append(UUID deskId, UUID id, String key, Command c) {
        db.update("""
            INSERT INTO journal(desk_id, application_id, request_key, action, allotted_shares, final_price_paise)
            VALUES (?, ?, ?, ?, ?, ?)
            """, deskId, id, key, c.action().name(), c.allottedShares(), c.finalPricePaise());
    }

    private Book load(UUID deskId) {
        // The lock spans validation, the balance check and the journal append for this investor.
        if (db.queryForList("SELECT id FROM desk WHERE id=? FOR UPDATE", UUID.class, deskId).isEmpty()) {
            throw new Missing();
        }
        Book book = new Book();
        db.query("""
            SELECT j.*, f.symbol, f.route, f.lots, f.limit_paise
              FROM journal j JOIN application_form f ON f.application_id=j.application_id AND f.desk_id=j.desk_id
             WHERE j.desk_id=? ORDER BY j.seq
            """, (RowCallbackHandler) rs -> {
                UUID id = rs.getObject("application_id", UUID.class);
                Bid bid = book.bids.get(id);
                if (bid == null) {
                    Form form = new Form(rs.getString("symbol"), Route.valueOf(rs.getString("route")),
                        rs.getInt("lots"), rs.getObject("limit_paise", Long.class), true);
                    bid = new Bid(id, form);
                }
                Command c = new Command(Action.valueOf(rs.getString("action")),
                    rs.getObject("allotted_shares", Integer.class), rs.getObject("final_price_paise", Long.class));
                book.record(bid, rs.getString("request_key"), c, rs.getObject("occurred_at", OffsetDateTime.class).toInstant());
            }, deskId);
        return book;
    }

    private record Request(UUID target, Form form, Command command) {}
    static final class Missing extends RuntimeException {}

    private static final class Book {
        final Map<UUID,Bid> bids = new LinkedHashMap<>();
        final Map<String,Request> keys = new HashMap<>();
        long ledger() { return OPENING_BALANCE - bids.values().stream().mapToLong(b -> b.debited).sum(); }
        long blocked() { return bids.values().stream().mapToLong(b -> b.held).sum(); }

        boolean replay(String key, Request next) {
            Request prior = keys.get(key);
            if (prior == null) return false;
            if (!next.equals(prior)) throw new Conflict("This idempotency key already identifies a different request.");
            return true;
        }

        void record(Bid bid, String key, Command command, Instant at) {
            bids.putIfAbsent(bid.id, bid);
            Bid.Note note = bid.accept(command, ledger() - blocked());
            long balance = ledger(), holds = blocked();
            if (holds > balance) throw new IllegalStateException("Account overdrawn.");
            bid.history.add(new Entry(at, command.action(), note.actor(), note.detail(), balance, holds, balance - holds));
            keys.put(key, command.action() == Action.APPLY
                ? new Request(null, bid.form, command) : new Request(bid.id, null, command));
        }

        Desk view() {
            return new Desk(OPENING_BALANCE, ledger(), blocked(), ledger() - blocked(), RETAIL_LIMIT,
                ISSUES, bids.values().stream().map(Bid::view).toList());
        }
    }
}
