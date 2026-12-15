package dev.azmcode.ledger.repository;

import dev.azmcode.ledger.domain.Transfer;
import java.util.List;
import java.util.Optional;

public interface TransferRepository {
    void save(Transfer transfer);
    Optional<Transfer> findByIdempotencyKey(String key);
    List<Transfer> findAll();
}
