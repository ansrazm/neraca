package dev.azmcode.ledger.service;

import java.util.function.Supplier;

/**
 * Runs a unit of work all-or-nothing. The service layer stays framework-free by depending on this
 * tiny port instead of Spring's transaction API: the in-memory profile uses {@link #NONE}, the
 * "postgres" profile supplies a real database transaction (see PostgresConfig).
 */
public interface Atomic {

    <T> T execute(Supplier<T> work);

    /** No transaction: just runs the work. Correct for the in-memory repositories. */
    Atomic NONE = new Atomic() {
        @Override
        public <T> T execute(Supplier<T> work) {
            return work.get();
        }
    };
}
