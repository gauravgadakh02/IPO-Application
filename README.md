# IPO Lab

A Spring Boot project for learning Indian mainboard retail IPO processing. Run a bank ASBA or broker UPI journey against fictional institutions. The simulator has no external partner connections, customer credentials or real money.

## Start here

1. Extract the ZIP. Open a terminal in the extracted folder containing this README and the JAR.
2. Check `java -version`. Use Java 21. Run `java -jar ipo-lab.jar`.
3. Visit [http://127.0.0.1:8080](http://127.0.0.1:8080) on the same machine. If the port is busy, run `java -jar ipo-lab.jar --server.port=8090` and open port 8090 instead.
4. Keep the terminal open. Press Ctrl+C to stop. The included JAR runs without Maven, a separate database or internet access.

The in-memory H2 database clears on process exit. Each browser session gets its own practice account. A session expires after four hours of inactivity. **New demo** switches the current browser session to a fresh account. These controls are for local practice only.

## First exercise

Keep the default Sahyadri Solar order, two lots at cut-off and Bank ASBA. Accept the simulated block and choose **Apply in demo**. Follow the blue buttons. After **Close bidding**, keep the prefilled 150 shares at ₹98. Confirm debit, release, and demat credit. The ₹1,00,000 starting account ends at ₹85,300 with no lien and 150 shares. Select **New demo**, switch to Broker UPI and try zero shares. Each screen identifies whose response you are simulating.

For an incident, choose **Simulate timeout** after the bank marks the lien. Check the hold and original order status. Resolve the original as rejected, then confirm release. A timeout alone cannot prove the outcome.

## Build and read the code

Use a complete JDK 21 and Apache Maven 3.9.x. Dependency resolution on the first source build needs access to Maven Central. Open this directory as a Maven project in IntelliJ IDEA, or run the following from it.

```sh
mvn clean verify
java -jar target/ipo-lab.jar
```

The JAR in the project root is the packaged build. After a code change, run the rebuilt JAR in target. To run from sources during development, use `mvn spring-boot:run`.

| File | What to read |
| --- | --- |
| src/main/java/in/ipolab/IpoLabApplication.java | Spring Boot entry point |
| src/main/java/in/ipolab/LabController.java | Session boundary, REST methods and error responses |
| src/main/java/in/ipolab/Models.java | Request, response, event and phase definitions |
| src/main/java/in/ipolab/IssueCatalog.java | Issue rules, paise, lot sizing, caps and consent |
| src/main/java/in/ipolab/Bid.java | Allowed transitions and settlement arithmetic |
| src/main/java/in/ipolab/LabService.java | One transaction per command, desk row lock, journal replay and duplicate handling |
| src/main/resources/schema.sql | H2 tables and constraints |
| src/main/resources/static/ | HTML, CSS, JavaScript and locally served DM Sans with its OFL license |
| src/test/java/in/ipolab/LabTest.java | 12 tests including racing holds from different IPOs |
| docs/API.md | HTTP examples, payloads, state transitions and failure behaviour |
| docs/Partner-Contracts.md | Suggested bank and broker operations, data fields and reconciliation examples |
| docs/IPO-Lab.postman_collection.json | Two end-to-end local Postman workflows |
| docs/IPO_Application_Guide.pdf | Partner responsibilities, eIPO routes, settlement examples and go-live checklist |

## Boundaries

- One fictional applicant per session, one form per symbol, one bid per form. Reuse a symbol in a fresh demo. Only the three open sample issues accept bids. No production calendar, onboarding or actual issue data.
- The simulator combines exchange acknowledgement and successful depository validation in one event. It separates UPI approval and bank confirmation to show the two facts. The registrar quantity is a test input. The demo never predicts allotment.
- Real partners may combine settlement messages, execute steps asynchronously or report out of order. This lab processes debit, any residual release and then credit sequentially for teaching. Complete in this app means the simulated financial and demat steps have finished, not a listing confirmation.
- A withdrawal is available in the ready phase only. Bid revision, partial release failures, remediating failed debits and production file processing are design topics in the guide. They are outside the executable demo.
- Never expose this server to a public network. Simulation routes intentionally let a learner act as a bank, exchange, registrar or depository. A real service needs authenticated customers, verified partner updates, durable storage, reconciliation, access control and an approved market participant. See the guide before designing a production adapter.
