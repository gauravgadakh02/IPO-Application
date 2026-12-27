package in.ipolab;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;
import static in.ipolab.Models.*;
import static in.ipolab.Models.Route.*;
import static in.ipolab.Models.Action.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class LabTest {
    @Autowired LabService lab;
    UUID desk;
    final Form bank = new Form("SAHYADRI", BANK_ASBA, 2, null, true);
    final Form broker = new Form("SAHYADRI", BROKER_UPI, 2, null, true);
    @BeforeEach void setup() { desk = lab.newDesk(); }
    String key() { return UUID.randomUUID().toString(); }
    Application bid() { return lab.read(desk).applications().getFirst(); }
    void apply(Form f) { lab.apply(desk, key(), f); }
    void doSteps(Action... actions) {
        for (Action a : actions) lab.change(desk, bid().id(), key(), Command.of(a));
    }
    void allot(int qty, long price) {
        lab.change(desk, bid().id(), key(), new Command(ALLOT, qty, price));
    }
    void closeDirect() { apply(bank); doSteps(CONFIRM_BLOCK, ACK_BID, CLOSE_BIDDING); }
    void checkMoney(long ledger, long held, long available) {
        Desk d = lab.read(desk);
        assertEquals(ledger * 100, d.ledgerPaise());
        assertEquals(held * 100, d.blockedPaise());
        assertEquals(available * 100, d.availablePaise());
    }

    @Test void bankPartial() {
        apply(bank);
        checkMoney(100000,0,100000);
        doSteps(CONFIRM_BLOCK);
        checkMoney(100000,30000,70000);
        assertNull(bid().exchangeRef());
        doSteps(ACK_BID, CLOSE_BIDDING);
        allot(150,9800);
        assertEquals("PARTIAL", bid().result());
        checkMoney(100000,30000,70000);
        doSteps(CONFIRM_DEBIT);
        checkMoney(85300,15300,70000);
        doSteps(CONFIRM_RELEASE);
        checkMoney(85300,0,85300);
        assertEquals(0,bid().creditedShares());
        doSteps(CONFIRM_CREDIT);
        assertEquals(150,bid().creditedShares());
        assertTrue(bid().allowed().isEmpty());
    }

    @Test void upiNoShares() {
        apply(broker);
        doSteps(ACK_BID, APPROVE_MANDATE);
        checkMoney(100000,0,100000);
        doSteps(CONFIRM_BLOCK, CLOSE_BIDDING);
        allot(0,9900);
        checkMoney(100000,30000,70000);
        doSteps(CONFIRM_RELEASE);
        checkMoney(100000,0,100000);
        assertEquals("REVOKED",bid().mandateStatus());
        assertEquals("NO_ALLOTMENT",bid().result());
    }

    @Test void fullAtCapSkipsRelease() {
        closeDirect(); allot(300,10000); doSteps(CONFIRM_DEBIT);
        assertEquals(Phase.CREDIT_PENDING,bid().phase());
        doSteps(CONFIRM_CREDIT);
        checkMoney(70000,0,70000);
        assertEquals(300,bid().creditedShares());
    }

    @Test void lowerPriceFullQuantityAlsoUnblocks() {
        closeDirect(); allot(300,9800);
        doSteps(DEBIT_TIMEOUT);
        assertThrows(Conflict.class, () -> doSteps(CONFIRM_DEBIT));
        doSteps(RECONCILE_DEBIT, RELEASE_TIMEOUT);
        checkMoney(70600,600,70000);
        doSteps(RECONCILE_RELEASE,CONFIRM_CREDIT);
        checkMoney(70600,0,70600);
    }

    @Test void unknownUploadIsNotARejection() {
        apply(bank); doSteps(CONFIRM_BLOCK,BID_TIMEOUT);
        assertThrows(Conflict.class, () -> doSteps(CONFIRM_RELEASE));
        checkMoney(100000,30000,70000);
        doSteps(RECONCILE_REJECTED,CONFIRM_RELEASE);
        checkMoney(100000,0,100000);
        assertEquals("BID_REJECTED",bid().result());
    }

    @Test void withdrawalNeedsTwoConfirmations() {
        apply(bank); doSteps(CONFIRM_BLOCK,ACK_BID,REQUEST_WITHDRAWAL);
        assertThrows(Conflict.class, () -> doSteps(CLOSE_BIDDING));
        doSteps(CONFIRM_WITHDRAWAL);
        checkMoney(100000,30000,70000);
        doSteps(CONFIRM_RELEASE);
        checkMoney(100000,0,100000);
    }

    @Test void invalidApplications() {
        for (Form bad : List.of(
            new Form("TARU",BANK_ASBA,1,null,true),
            new Form("SAHYADRI",BANK_ASBA,0,null,true),
            new Form("SAHYADRI",BANK_ASBA,14,null,true),
            new Form("SAHYADRI",BANK_ASBA,2,9400L,true),
            new Form("NILA",BROKER_UPI,1,null,false))) {
            assertThrows(IllegalArgumentException.class, () -> apply(bad));
        }
        assertTrue(lab.read(desk).applications().isEmpty());
    }

    @Test void lowBidAndInvalidResult() {
        apply(new Form("SAHYADRI", BANK_ASBA, 2, 9600L,true));
        doSteps(CONFIRM_BLOCK, ACK_BID, CLOSE_BIDDING);
        checkMoney(100000,28800,71200);
        assertThrows(IllegalArgumentException.class, () -> allot(150,9800));
        assertThrows(IllegalArgumentException.class, () -> allot(301,9500));
        assertThrows(IllegalArgumentException.class, () -> allot(0,10001));
        assertThrows(IllegalArgumentException.class, () -> allot(-1,9500));
        allot(0,9800); doSteps(CONFIRM_RELEASE);
        assertEquals("BELOW_PRICE",bid().result());
        checkMoney(100000,0,100000);
    }

    @Test void replayDuplicateAndIsolation() {
        lab.apply(desk,"a",bank);
        UUID id = bid().id();
        lab.apply(desk,"a",bank);
        assertThrows(Conflict.class, () -> lab.apply(desk,"a",broker));
        assertThrows(Conflict.class, () -> apply(bank));
        assertThrows(LabService.Missing.class, () -> lab.change(lab.newDesk(),id,"b",Command.of(CONFIRM_BLOCK)));
        lab.change(desk,id,"b",Command.of(CONFIRM_BLOCK));
        lab.change(desk,id,"b",Command.of(CONFIRM_BLOCK));
        assertThrows(Conflict.class, () -> lab.change(desk,id,"b",Command.of(ACK_BID)));
        assertEquals(2,bid().history().size());
        checkMoney(100000,30000,70000);
    }

    @Test void declinedNoLien() {
        apply(broker); doSteps(ACK_BID,DECLINE_MANDATE);
        assertEquals(Phase.COMPLETE,bid().phase());
        assertNull(bid().blockRef());
        assertThrows(Conflict.class, () -> doSteps(CONFIRM_BLOCK));
        checkMoney(100000,0,100000);
    }

    @Test void phaseGuard() {
        apply(bank);
        assertThrows(Conflict.class, () -> doSteps(ACK_BID));
        doSteps(CONFIRM_BLOCK,ACK_BID);
        assertThrows(Conflict.class, () -> allot(150,9900));
        doSteps(CLOSE_BIDDING,REJECT_APPLICATION,CONFIRM_RELEASE);
        assertEquals("APPLICATION_REJECTED",bid().result());
    }

    @Test void concurrentHoldsRespectSharedFunds() throws Exception {
        apply(new Form("SAHYADRI",BANK_ASBA,4,null,true));
        apply(new Form("NILA",BANK_ASBA,4,null,true));
        var applications = lab.read(desk).applications();
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> results = applications.stream().map(a -> pool.submit(() -> {
                start.await();
                try {
                    lab.change(desk,a.id(),key(),Command.of(CONFIRM_BLOCK));
                    return 1;
                } catch (Conflict expected) { return 0; }
            })).toList();
            start.countDown();
            assertEquals(1,results.get(0).get(10, TimeUnit.SECONDS) + results.get(1).get(10,TimeUnit.SECONDS));
            assertTrue(lab.read(desk).availablePaise() >= 0);
        }
    }
}
