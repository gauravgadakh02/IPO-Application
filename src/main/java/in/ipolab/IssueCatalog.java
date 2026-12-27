package in.ipolab;

import java.util.List;
import static in.ipolab.Models.*;

/** A fixed, fictional mainboard issue feed. All amounts in the API are integer paise. */
final class IssueCatalog {
    static final long RETAIL_LIMIT = 20_000_000L;  // ₹2,00,000 per application
    static final long OPENING_BALANCE = 10_000_000L; // ₹1,00,000 per sandbox
    static final List<Issue> ISSUES = List.of(
        new Issue("SAHYADRI", "Sahyadri Solar", "Renewable energy", 150, 9500, 10000, true),
        new Issue("NILA", "Nila Freight", "Logistics", 30, 45500, 48000, true),
        new Issue("KORA", "Kora Health", "Healthcare", 48, 28000, 30000, true),
        new Issue("TARU", "Taru Systems", "Technology", 60, 22500, 24500, false)
    );

    static Issue issue(String symbol) {
        return ISSUES.stream().filter(i -> i.symbol().equals(symbol)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Choose an issue from the catalogue."));
    }

    static Issue validate(Form f) {
        Issue issue = issue(f.symbol());
        require(issue.open(), "This demo issue is not open for bidding.");
        require(f.route() != null, "Choose bank ASBA or broker UPI.");
        require(f.consent(), "Confirm the simulated funds block before applying.");
        require(f.lots() >= 1 && f.lots() <= 1000, "Choose a positive number of lots within the retail limit.");
        long price = f.limitPaise() == null ? issue.capPaise() : f.limitPaise();
        require(price >= issue.floorPaise() && price <= issue.capPaise(), "Bid price must be inside the price band.");
        require(price * issue.lotSize() * f.lots() <= RETAIL_LIMIT, "This demo supports retail bids up to ₹2,00,000.");
        return issue;
    }

    static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }
    private IssueCatalog() {}
}
