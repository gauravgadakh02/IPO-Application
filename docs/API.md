# IPO Lab HTTP API

Local example only. Start the JAR first. Keep the session cookie across all calls. Import the adjacent Postman collection and run either folder in order with cookies enabled. Each folder starts a fresh practice desk. The requests can also be sent from a shell.

## Endpoints

| Method | Local path | Purpose |
| --- | --- | --- |
| GET | /api/desk | Read the current practice account, issue master, applications, allowed actions and activity |
| POST | /api/applications | Authorise one new simulated application |
| POST | /api/applications/{id}/withdraw | Request withdrawal while the demo bid is ready |
| POST | /api/demo/applications/{id}/events | Inject one simulated outcome. Never expose this interface in a real product |
| POST | /api/demo/new | Start another practice desk in this session. Requires X-Lab-Reset header set to new |

For apply, withdraw and event requests, provide a fresh Idempotency-Key of 1 to 80 ASCII letters, digits, underscores or hyphens. Reuse that exact key and payload for a retry. A repeat returns the latest desk without reapplying the command. Changing the payload or target under an accepted key returns HTTP 409. The reset operation is a separate UI control and is not idempotent.

## Try a bank ASBA bid

Use the same terminal for every line. These shell examples use curl, Python 3 and a temporary cookie file. Start from a new session.

```bash
base=http://127.0.0.1:8080/api
cookies=$(mktemp)
curl -fsS -c "$cookies" "$base/desk"
curl -fsS -b "$cookies" "$base/applications" \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: apply-001' \
  -d '{"symbol":"SAHYADRI","route":"BANK_ASBA","lots":2,"limitPaise":null,"consent":true}' > desk.json
id=$(python3 -c 'import json; print(json.load(open("desk.json"))["applications"][-1]["id"])')
send_ipo_event() {
  curl -fsS -b "$cookies" "$base/demo/applications/$id/events" \
    -H 'Content-Type: application/json' -H "Idempotency-Key: $1" -d "$2" > desk.json
  python3 -c 'import json; d=json.load(open("desk.json")); print(d["applications"][-1]["phase"], "available INR", d["availablePaise"]/100)'
}
send_ipo_event bank-01 '{"action":"CONFIRM_BLOCK"}'
send_ipo_event bid-02 '{"action":"ACK_BID"}'
send_ipo_event close-03 '{"action":"CLOSE_BIDDING"}'
send_ipo_event rta-04 '{"action":"ALLOT","allottedShares":150,"finalPricePaise":9800}'
send_ipo_event debit-05 '{"action":"CONFIRM_DEBIT"}'
send_ipo_event release-06 '{"action":"CONFIRM_RELEASE"}'
send_ipo_event credit-07 '{"action":"CONFIRM_CREDIT"}'
```

Result is COMPLETE with 8,530,000 paise available, 1,470,000 debited, 1,530,000 released and 150 credited shares. The display uses rupees. The server stores integer paise. Quantity always means shares in an allotment event.

## Inputs and guards

- The two routes are BANK_ASBA and BROKER_UPI. Supply an open symbol, a positive whole lot count, and consent set to true. For cut-off, use null for limitPaise. Otherwise provide integer paise within the issue band. Amount = lots × lot size × (cap price or specified price). The server calculates amounts and enforces the demo retail cap. A form can be accepted while the subsequent bank block fails.
- Only the ALLOT event takes a share count and a price. Enter a price in the band. A positive allotment must be at least the minimum lot and no more than requested. A specific bid below the discovered price requires zero. The UI offers selected quantities. The API also accepts other valid integer quantities above the minimum.
- The response field applications[].allowed lists the valid next commands. History is ordered oldest first. Ledger and blocked snapshots in history cover the whole practice account. Application balances are for one order.
- The real bank owns the authoritative balance. Here the service derives account ledger = opening balance minus the sum of posted debits, then available = ledger minus the sum of active holds. For each confirmed block, original amount = active hold + posted debit + confirmed release. The demo uses a row lock to validate competing holds within a single database transaction.
- The demo has no external event ingestion. It recreates every bid from an immutable form and the ordered journal. Consent is a prerequisite for a stored form. In a live system preserve the exact consent terms, time, actor and issue rule version separately. Do not revalidate historical transactions using a changing issue master.

## Event sequences

| Case | Events after application |
| --- | --- |
| Direct ASBA ready | CONFIRM_BLOCK, ACK_BID |
| Broker UPI ready | ACK_BID, APPROVE_MANDATE, CONFIRM_BLOCK |
| Mandate unsuccessful | ACK_BID, DECLINE_MANDATE or EXPIRE_MANDATE |
| Insufficient funds | Use FAIL_BLOCK while awaiting the bank. CONFIRM_BLOCK checks spendable funds and returns 409 if insufficient |
| Exchange uncertainty | BID_TIMEOUT, then RECONCILE_ACCEPTED or RECONCILE_REJECTED. Release a held amount only on final failure |
| Exchange final rejection | REJECT_BID, then CONFIRM_RELEASE if the bank had already marked a lien |
| Withdrawal from READY | Use /withdraw with an empty JSON object, then CONFIRM_WITHDRAWAL and CONFIRM_RELEASE. DENY_WITHDRAWAL returns to READY |
| Post-close rejection | CLOSE_BIDDING, REJECT_APPLICATION, CONFIRM_RELEASE |
| Issue fails | ISSUE_FAILED from READY or AWAITING_ALLOTMENT, then CONFIRM_RELEASE |
| Allocation | CLOSE_BIDDING, ALLOT, CONFIRM_DEBIT if due, CONFIRM_RELEASE if any balance remains, CONFIRM_CREDIT if shares were allotted |
| Lost bank response | DEBIT_TIMEOUT plus RECONCILE_DEBIT, or RELEASE_TIMEOUT plus RECONCILE_RELEASE. These reconciliation actions model finding an existing successful posting |

A successful response is HTTP 200. Invalid data returns 400. A missing application in this session returns 404. A duplicate issue, invalid transition, insufficient available balance or key conflict returns 409. After a timeout check the current state before acting.

The local methods are teaching interfaces. The NSE operations in the guide have different permissions, schemas, units and authentication. Never send a local demo request to an exchange.
