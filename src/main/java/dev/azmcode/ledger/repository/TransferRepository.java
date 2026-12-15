package dev.azmcode.ledger.repository;

import dev.azmcode.ledger.domain.Transfer;
import java.util.List;
import java.util.Optional;

public interface TransferRepository {

    /**
     * Stores the transfer only if its idempotency key is free. Returns false when the key already exists,
     * meaning another request got there first; the caller must then return that request's transfer.
     * Transfers are append-only, so there is deliberately no overwrite.
     */
    boolean insertIfAbsent(Transfer transfer);

    Optional<Transfer> findByIdempotencyKey(String key);

    List<Transfer> findAll();
}
