package in.ipolab;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class Models {
    private Models() {}

    public enum Route { BANK_ASBA, BROKER_UPI }

    public enum Phase {
        BLOCK_PENDING, UPLOAD_PENDING, BID_UNKNOWN, MANDATE_PENDING, READY,
        WITHDRAWAL_PENDING, AWAITING_ALLOTMENT, DEBIT_PENDING, DEBIT_UNKNOWN,
        RELEASE_PENDING, RELEASE_UNKNOWN, CREDIT_PENDING, COMPLETE
    }
    public enum Action {
        APPLY, CONFIRM_BLOCK, FAIL_BLOCK, ACK_BID, REJECT_BID, BID_TIMEOUT,
        RECONCILE_ACCEPTED, RECONCILE_REJECTED, APPROVE_MANDATE, DECLINE_MANDATE,
        EXPIRE_MANDATE, REQUEST_WITHDRAWAL, CONFIRM_WITHDRAWAL, DENY_WITHDRAWAL,
        CLOSE_BIDDING, ALLOT, REJECT_APPLICATION, ISSUE_FAILED, CONFIRM_DEBIT,
        DEBIT_TIMEOUT, RECONCILE_DEBIT, CONFIRM_RELEASE, RELEASE_TIMEOUT,
        RECONCILE_RELEASE, CONFIRM_CREDIT
    }

    public record Issue(String symbol, String name, String industry, int lotSize,
                        long floorPaise, long capPaise, boolean open) {}
    public record Form(String symbol, Route route, int lots, Long limitPaise, boolean consent) {}
    public record Command(Action action, Integer allottedShares, Long finalPricePaise) {
        static Command of(Action action) { return new Command(action, null, null); }
    }
    public record Entry(Instant at, Action action, String actor, String detail,
                        long ledgerPaise, long blockedPaise, long availablePaise) {}
    public record Application(UUID id, Form form, int shares, long bidPaise, long amountPaise,
                              Phase phase, String bidStatus, String mandateStatus, String result,
                              String exchangeRef, String blockRef, Integer allottedShares, Long finalPricePaise,
                              long blockedPaise, long debitedPaise, long releasedPaise, int creditedShares,
                              List<Action> allowed, List<Entry> history) {}
    public record Desk(long openingPaise, long ledgerPaise, long blockedPaise, long availablePaise,
                       long retailLimitPaise, List<Issue> issues, List<Application> applications) {}
    static class Conflict extends RuntimeException {
        Conflict(String message) { super(message); }
    }
}
