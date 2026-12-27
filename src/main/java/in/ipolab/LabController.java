package in.ipolab;

import java.util.Map;
import java.util.UUID;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import static in.ipolab.Models.*;

@RestController
@RequestMapping("/api")
public class LabController {
    private final LabService lab;
    public LabController(LabService lab) { this.lab = lab; }

    private UUID desk(HttpSession session) {
        synchronized (session) {
            UUID id = (UUID) session.getAttribute("desk");
            if (id == null) {
                id = lab.newDesk();
                session.setAttribute("desk", id);
            }
            return id;
        }
    }

    @GetMapping("/desk")
    public Desk read(HttpSession session) { return lab.read(desk(session)); }

    @PostMapping(value="/applications", consumes="application/json")
    public Desk apply(HttpSession session, @RequestHeader("Idempotency-Key") String key,
                      @RequestBody Form form) {
        return lab.apply(desk(session), key, form);
    }

    @PostMapping("/applications/{id}/withdraw")
    public Desk withdraw(HttpSession session, @PathVariable UUID id,
                         @RequestHeader("Idempotency-Key") String key) {
        return lab.change(desk(session), id, key, Command.of(Action.REQUEST_WITHDRAWAL));
    }

    // Local teaching controls only. These deliberately simulate actors that must be external in production.
    @PostMapping(value="/demo/applications/{id}/events", consumes="application/json")
    public Desk simulate(HttpSession session, @PathVariable UUID id,
                         @RequestHeader("Idempotency-Key") String key, @RequestBody Command command) {
        IssueCatalog.require(command.action() != Action.REQUEST_WITHDRAWAL, "Use the withdrawal endpoint.");
        return lab.change(desk(session), id, key, command);
    }

    @PostMapping("/demo/new")
    public Desk fresh(HttpSession session, @RequestHeader("X-Lab-Reset") String reset) {
        IssueCatalog.require("new".equals(reset), "Start a new practice account from the demo.");
        synchronized (session) {
            UUID id = lab.newDesk();
            session.setAttribute("desk", id);
            return lab.read(id);
        }
    }

    @ExceptionHandler(Conflict.class) @ResponseStatus(HttpStatus.CONFLICT)
    Map<String,String> conflict(Conflict e) { return Map.of("message", e.getMessage()); }
    @ExceptionHandler(IllegalArgumentException.class) @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String,String> bad(IllegalArgumentException e) { return Map.of("message", e.getMessage()); }
    @ExceptionHandler(HttpMessageNotReadableException.class) @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String,String> malformed() { return Map.of("message", "Check the request fields and data types."); }
    @ExceptionHandler(LabService.Missing.class) @ResponseStatus(HttpStatus.NOT_FOUND)
    Map<String,String> missing() { return Map.of("message", "No such application in this practice account."); }
}
