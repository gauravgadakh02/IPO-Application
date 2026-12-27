package in.ipolab;

import java.util.*;
import static in.ipolab.Models.*;
import static in.ipolab.Models.Action.*;
import static in.ipolab.Models.Phase.*;
import static in.ipolab.IssueCatalog.require;

/**
 * Rebuilt from the immutable demo form and its confirmed events. No HTTP calls here.
 * An exchange receipt, a bank block and an allotment are independent facts.
 */
final class Bid {
    final UUID id;
    final Form form;
    final Issue issue;
    final int shares;
    final long bidPrice, amount;
    final boolean direct;
    final List<Entry> history = new ArrayList<>();

    Phase phase;
    String bidStatus = "NOT_SENT", mandate, result = "PENDING";
    String exchangeRef, blockRef;
    Integer allotted;
    Long finalPrice;
    long held, debited, released;
    int credited;

    Bid(UUID id, Form form) {
        this.id = id;
        this.form = form;
        issue = IssueCatalog.validate(form);
        direct = form.route() == Route.BANK_ASBA;
        shares = form.lots() * issue.lotSize();
        bidPrice = form.limitPaise() == null ? issue.capPaise() : form.limitPaise();
        amount = bidPrice * shares;
        mandate = direct ? "NOT_APPLICABLE" : "NOT_REQUESTED";
    }

    List<Action> allowed() {
        if (phase == null) return List.of(APPLY);
        return switch (phase) {
            case BLOCK_PENDING -> List.of(CONFIRM_BLOCK, FAIL_BLOCK);
            case UPLOAD_PENDING -> List.of(ACK_BID, BID_TIMEOUT, REJECT_BID);
            case BID_UNKNOWN -> List.of(RECONCILE_ACCEPTED, RECONCILE_REJECTED);
            case MANDATE_PENDING -> List.of(APPROVE_MANDATE, DECLINE_MANDATE, EXPIRE_MANDATE);
            case READY -> List.of(CLOSE_BIDDING, REQUEST_WITHDRAWAL, ISSUE_FAILED);
            case WITHDRAWAL_PENDING -> List.of(CONFIRM_WITHDRAWAL, DENY_WITHDRAWAL);
            case AWAITING_ALLOTMENT -> List.of(ALLOT, REJECT_APPLICATION, ISSUE_FAILED);
            case DEBIT_PENDING -> List.of(CONFIRM_DEBIT, DEBIT_TIMEOUT);
            case DEBIT_UNKNOWN -> List.of(RECONCILE_DEBIT);
            case RELEASE_PENDING -> List.of(CONFIRM_RELEASE, RELEASE_TIMEOUT);
            case RELEASE_UNKNOWN -> List.of(RECONCILE_RELEASE);
            case CREDIT_PENDING -> List.of(CONFIRM_CREDIT);
            case COMPLETE -> List.of();
        };
    }

    record Note(String actor, String detail) {}

    Note accept(Command c, long available) {
        require(c != null && c.action() != null, "Choose a valid action.");
        if (!allowed().contains(c.action())) throw new Conflict("This step is no longer available. Refresh your application.");
        if (c.action() != ALLOT) {
            require(c.allottedShares() == null && c.finalPricePaise() == null,
                "Only an ALLOT event may include shares or a final price.");
        }
        Note note = switch (c.action()) {
            case APPLY -> {
                phase = direct ? BLOCK_PENDING : UPLOAD_PENDING;
                yield new Note("Investor", direct ? "Authorised the bank to reserve the bid amount."
                                                   : "Sent the order to the broker for exchange submission.");
            }
            case CONFIRM_BLOCK -> {
                if (amount > available) throw new Conflict("Insufficient available funds. Use the failed block scenario or release another hold.");
                blockRef = reference(direct ? "LIEN" : "UPI");
                held = amount;
                phase = direct ? UPLOAD_PENDING : READY;
                if (!direct) mandate = "BLOCKED";
                yield new Note("Investor bank", direct ? "Lien marked. The bank still needs an exchange receipt."
                                                       : "Bank confirmed the UPI hold. The bid and block now match.");
            }
            case FAIL_BLOCK -> {
                if (!direct) mandate = "FAILED";
                finish("BLOCK_FAILED");
                yield new Note("Investor bank", "Bank confirmed the block failed. No money is reserved.");
            }
            case ACK_BID, RECONCILE_ACCEPTED -> {
                bidStatus = "ACCEPTED";
                exchangeRef = reference("BID");
                phase = direct ? READY : MANDATE_PENDING;
                if (!direct) mandate = "REQUESTED";
                yield new Note("Exchange", direct ? "Bid and demat details verified. Both confirmations are on file."
                    : "Bid and demat details verified. The sponsor bank requested a UPI mandate.");
            }
            case BID_TIMEOUT -> {
                bidStatus = "UNKNOWN";
                phase = BID_UNKNOWN;
                yield new Note("Exchange", "Response missing. Check the original order before taking any further action.");
            }
            case REJECT_BID, RECONCILE_REJECTED -> {
                bidStatus = "REJECTED";
                finish("BID_REJECTED");
                yield new Note("Exchange", held > 0 ? "Final rejection received. The existing lien still needs release."
                                                    : "Final rejection received before a mandate was requested.");
            }
            case APPROVE_MANDATE -> {
                mandate = "APPROVED";
                phase = BLOCK_PENDING;
                yield new Note("UPI app", "Investor authorised the mandate. Waiting for bank confirmation of the hold.");
            }
            case DECLINE_MANDATE, EXPIRE_MANDATE -> {
                mandate = c.action() == DECLINE_MANDATE ? "DECLINED" : "EXPIRED";
                finish("MANDATE_" + mandate);
                yield new Note("UPI app", "Mandate ended without a bank block. This bid cannot proceed to allotment.");
            }
            case REQUEST_WITHDRAWAL -> {
                phase = WITHDRAWAL_PENDING;
                yield new Note("Investor", "Withdrawal requested. The existing lien remains until confirmation.");
            }
            case CONFIRM_WITHDRAWAL -> {
                bidStatus = "WITHDRAWN";
                finish("WITHDRAWN");
                yield new Note("Exchange", "Withdrawal confirmed. Awaiting release from the bank.");
            }
            case DENY_WITHDRAWAL -> {
                phase = READY;
                yield new Note("Exchange", "Withdrawal refused. The original bid remains active.");
            }
            case CLOSE_BIDDING -> {
                phase = AWAITING_ALLOTMENT;
                yield new Note("Exchange", "Bidding closed. The registrar reconciles valid bids and confirmed blocks.");
            }
            case ISSUE_FAILED, REJECT_APPLICATION -> {
                finish(c.action() == ISSUE_FAILED ? "ISSUE_FAILED" : "APPLICATION_REJECTED");
                yield new Note("Registrar", "Final failure confirmed. Release is due on the full remaining block.");
            }
            case ALLOT -> recordAllotment(c);
            case DEBIT_TIMEOUT -> {
                phase = DEBIT_UNKNOWN;
                yield new Note("Investor bank", "Debit result missing. Reconcile against the original bank reference.");
            }
            case CONFIRM_DEBIT, RECONCILE_DEBIT -> {
                debited = allotted * finalPrice;
                held -= debited;
                phase = held > 0 ? RELEASE_PENDING : CREDIT_PENDING;
                if (!direct) mandate = "EXECUTED";
                yield new Note("Investor bank", "Confirmed payment for allotted shares from the existing hold.");
            }
            case RELEASE_TIMEOUT -> {
                phase = RELEASE_UNKNOWN;
                yield new Note("Investor bank", "Release result missing. The displayed balance is the last confirmed position.");
            }
            case CONFIRM_RELEASE, RECONCILE_RELEASE -> {
                released = held;
                held = 0;
                if (!direct && debited == 0) mandate = "REVOKED";
                phase = debited > 0 ? CREDIT_PENDING : COMPLETE;
                yield new Note("Investor bank", "Remaining lien removed. The unused amount is available again.");
            }
            case CONFIRM_CREDIT -> {
                credited = allotted;
                phase = COMPLETE;
                yield new Note("Depository", "Demat credit confirmed for " + credited + " shares.");
            }
        };
        checkBalance();
        return note;
    }

    private Note recordAllotment(Command c) {
        require(c.allottedShares() != null && c.finalPricePaise() != null, "Enter both the allotted quantity and final price.");
        int qty = c.allottedShares();
        long price = c.finalPricePaise();
        require(price >= issue.floorPaise() && price <= issue.capPaise(), "Final price must be inside the issue band.");
        require(qty >= 0 && qty <= shares && (qty == 0 || qty >= issue.lotSize()),
            "Choose zero shares or at least one lot, up to the quantity applied for.");
        require(qty == 0 || price <= bidPrice, "A bid below the final issue price can receive zero shares only.");
        allotted = qty;
        finalPrice = price;
        result = price > bidPrice ? "BELOW_PRICE" : qty == 0 ? "NO_ALLOTMENT" : qty == shares ? "FULL" : "PARTIAL";
        phase = qty > 0 ? DEBIT_PENDING : RELEASE_PENDING;
        return new Note("Registrar", "Approved result received for " + qty + " of " + shares + " shares. Bank settlement is separate.");
    }

    private void finish(String reason) {
        result = reason;
        phase = held > 0 ? RELEASE_PENDING : COMPLETE;
    }

    private String reference(String prefix) {
        return prefix + "-" + id.toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    private void checkBalance() {
        long originalBlock = blockRef == null ? 0 : amount;
        if (held < 0 || released < 0 || debited < 0 || held + debited + released != originalBlock
                || (phase == COMPLETE && held != 0)
                || (credited > 0 && debited != credited * finalPrice)) {
            throw new IllegalStateException("Settlement invariant violated.");
        }
    }

    Application view() {
        return new Application(id, form, shares, bidPrice, amount, phase, bidStatus, mandate, result,
            exchangeRef, blockRef, allotted, finalPrice, held, debited, released, credited, allowed(), List.copyOf(history));
    }
}
