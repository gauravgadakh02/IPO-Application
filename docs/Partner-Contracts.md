# From classroom commands to partner contracts

The only API implemented by this project is the local API in [API.md](API.md). This design note describes the next integration work for an approved participant. The operation names in the tables below are **illustrative internal Java methods**. There is no universal public HTTP endpoint for marking an IPO lien.

## Pick an integration boundary

- **Bank channel.** Reuse bank sign-in, account ownership, transaction authorisation and the bank’s approved ASBA service. If that service already uploads bids and consumes registrar files, the mobile channel should not send a second bid or debit. Get issue, order and fund status from that service.
- **Broker channel.** Use the authorised broker's issue, application and status services. The broker or its exchange adapter routes orders. The UPI app handles approval. The investor's own bank posts the hold. Ask which sponsor-bank statuses the broker forwards. A broker-facing product should not call a bank's private debit API.
- **Participant back office.** Only implement the lower-level interfaces that the bank or exchange member assigns to you. Obtain the current protocol, test accounts, connectivity requirements, access to a test environment, response-code dictionary, cut-off calendar, reconciliation files, correction procedure and sign-off plan.

## Before a bid

| Suggested operation | Input to agree | Output or evidence |
| --- | --- | --- |
| listIssues, getIssue, getCalendar | Venue, market segment, reference date, investor category | Issue ID, symbol, instrument, lot size, allowed price increments, price band, category limits, cut-off availability, bidding and modification windows, holiday calendar, revisions, offer document |
| getInvestor, getEligibleAccounts | Authenticated customer or broker reference | Verification status, eligible account references, ownership, masked account details, bank and demat choices, restrictions |
| verifyDemat | Applicant reference, PAN, depository, DP ID and client ID or beneficiary ID in the specified format | Verified, pending or mismatch and the authorised correction process. The exchange may perform this check as part of bid processing |
| authoriseApplication | Issue version, quantity, price selection, funding route, consent and customer authentication | Transaction authorisation reference, timestamp, terms version and replay protection. Never collect a UPI PIN |
| reserveApplicationNumber | Issue, channel, applicant reference | Unique partner-compatible number. Keep it separate from the application UUID and bid number |

## Bidding, funding and settlement

| Suggested operation | Route and owner | Evidence to reconcile |
| --- | --- | --- |
| placeHold, findHold | Direct bank ASBA, bank CBS or ASBA service | Application number, account token, amount, currency, purpose, request key, hold reference, confirmed amount and status |
| submitBid, queryBid | Exchange member, bank or approved order service | Application number, symbol, bid lines, price flag, route detail, holder checks, order reference, bid reference, business response and timestamps |
| amendBid, cancelBid | Same submitting participant | Original bid references, version, permitted changes and revised amount. Capture acceptance, rejection, modified hold or replacement mandate separately |
| getMandateStatus | UPI route, via the designated participant | Mandate reference if available, issuer-bank response, requested amount, blocked amount, status, reason and expiry. A sponsor acknowledgement alone does not establish a bank block |
| importResult | Registrar or permitted exchange/partner report | File version, issue, application number, result, final price, shares, rejection reason. An absent record can indicate an incomplete feed |
| importSettlementInstructions | Registrar through the specified channel to SCSB or sponsor bank | Authenticated instruction identifiers, debit and unblock amounts, control totals, record count, time, version and any correction notice |
| executeDebitAgainstHold, getPosting | Responsible bank under valid instructions | Original hold, debit transaction ID, amount, accounting date, bank posting evidence and remaining hold. With UPI, the sponsor bank routes execution under the approved mandate |
| releaseHold, getHoldStatus | Responsible bank under valid instructions | Hold reference, amount released, release reference, residual amount and completion time. Full, partial or zero release may be correct |
| getCreditStatus | Authorised depository, DP, registrar or broker feed | ISIN, credited quantity, masked demat reference, corporate action ID, confirmation time and any discrepancy |
| notifyInvestor, openCase | Customer channel and support tools | Masked status, delivery outcome, reason, case owner, next check and deadline |

The payment amount owed is the allotted quantity times the applicable final price for this simple retail example. Use the authorised allocation and settlement data for actual issues, especially those involving discounts or reservations.

## One order across five systems

This example uses invented internal identifiers and integer paise. Persist the actual identifiers supplied by partners. An internal UUID or a demo label cannot substitute for an exchange-issued reference.

| Evidence | Example value | Business fact |
| --- | --- | --- |
| Application | APP-42, SAHYADRI, 300 shares, cut-off | Customer consent to apply |
| Bank | HOLD-72, 3000000 paise | ₹30,000 confirmed hold |
| Exchange | ORDER-19, BID-53, verified | Bid accepted and demat verification succeeded |
| Registrar | RESULT-08, 150 shares at 9800 paise | Approved allotment costs ₹14,700 |
| Bank settlement | DR-37 for 1470000 and REL-84 for 1530000 | Cash reconciled, remaining hold zero |
| Depository | CREDIT-15, 150 shares | Securities credited |

## Operating rules for the real adapter

1. Store state by issue, venue, application and bid reference. Keep funding, exchange, allotment, debit, release and demat status independently. One coarse success flag hides exceptions.
2. In a short database transaction, commit the intended state and an outbound work item together. A worker sends it with the agreed idempotency identifier. Do not hold the account database lock over a remote call.
3. Authenticate the sender of incoming events or files as required by the agreement. Match the reference, account, currency, amount, issue and version. Deduplicate by source plus event or file ID. Quarantine a conflicting reuse of an ID. Retain masked audit evidence.
4. For a timeout, query by the original reference. A definitive failure, a pending operation and a missing response require different actions. If a hold exists but upload fails, obtain conclusive bid status and use the bank's authorised release procedure. Check the resulting hold balance.
5. Reconcile all channels after close. Compare exchange orders, confirmed holds or UPI records, final registrar outcomes, settlement instructions, postings and demat credits. Record mismatched counts, values and stale pending cases. Escalate according to the partner’s deadlines.
6. During a revision, preserve the accepted version until the partner confirms the change. Follow the prescribed sequence for an increased hold or a replacement mandate. Release a surplus only when the revised obligation and the authority to release it are established.
7. At go-live, remove demo mutation routes, restrict customer access to owned records, apply transaction authorisation and authenticated partner access, protect secrets and personal data, and obtain security, operational and compliance sign-off.

## Published references

- [SEBI ICDR Master Circular](https://www.sebi.gov.in/sebi_data/attachdocs/feb-2026/1770636136785.pdf) covers direct ASBA, UPI, reconciliation and post-issue timelines.
- [NSE eIPO FAQs](https://nsearchives.nseindia.com/web/sites/default/files/inline-files/FAQs-on-eIPO.pdf) describe participant responsibilities and order status.
- [NSE eIPO Web API, October 2026](https://nsearchives.nseindia.com/web/mediaattachment/2026-10/EIPO-WEB_API_2.0.0_20261029184733.pdf) specifies the versioned member and bank interface. The table on page 5 of the included guide maps the relevant operations.
- [SEBI direct ASBA banks](https://www.sebi.gov.in/sebiweb/other/OtherAction.do?doRecognisedFpi=yes&intmId=34) lists recognised direct ASBA banks for equity issuances.
