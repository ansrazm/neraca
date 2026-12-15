package dev.azmcode.ledger.repository;

import dev.azmcode.ledger.domain.Transfer;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryTransferRepository implements TransferRepository {
    private final Map<String, Transfer> byKey = new ConcurrentHashMap<>();

    @Override public boolean insertIfAbsent(Transfer transfer) {
        return byKey.putIfAbsent(transfer.idempotencyKey(), transfer) == null;
    }

    @Override public Optional<Transfer> findByIdempotencyKey(String key) { return Optional.ofNullable(byKey.get(key)); }

    @Override public List<Transfer> findAll() { return List.copyOf(byKey.values()); }
}
