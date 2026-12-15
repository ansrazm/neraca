package dev.azmcode.ledger.web;

import dev.azmcode.ledger.domain.Money;
import dev.azmcode.ledger.domain.Transfer;
import dev.azmcode.ledger.domain.TransferCommand;
import dev.azmcode.ledger.service.TransferService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// TEMPORARY: disabled under the postgres profile until the JDBC transfer path lands (patch 2b-2b).
@Profile("!postgres")
@RestController
@RequestMapping("/transfers")
public class TransferController {

    private static final int MAX_KEY_LENGTH = 255;

    private final TransferService transfers;

    public TransferController(TransferService transfers) {
        this.transfers = transfers;
    }

    /**
     * Moves money between two accounts. The Idempotency-Key header is mandatory:
     * replaying the same key with the same body returns the original transfer without moving money again;
     * the same key with a different body is rejected with 409.
     */
    @PostMapping
    public ResponseEntity<TransferResponse> transfer(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestBody TransferRequest req) {
        if (idempotencyKey.isBlank() || idempotencyKey.length() > MAX_KEY_LENGTH) {
            throw new IllegalArgumentException("Idempotency-Key must be 1-" + MAX_KEY_LENGTH + " characters");
        }
        if (req.fromAccountId() == null || req.toAccountId() == null) {
            throw new IllegalArgumentException("fromAccountId and toAccountId are required");
        }
        if (req.amount() == null || req.currency() == null) {
            throw new IllegalArgumentException("amount and currency are required");
        }
        TransferCommand cmd = new TransferCommand(idempotencyKey, req.fromAccountId(), req.toAccountId(),
                new Money(req.amount(), req.currency()));
        Transfer transfer = transfers.transfer(cmd);
        return ResponseEntity.status(HttpStatus.CREATED).body(TransferResponse.from(transfer));
    }
}
