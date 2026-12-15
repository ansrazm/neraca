package dev.azmcode.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Runs the Stage 1 scenarios (including the concurrency ones) under Maven, so `mvn test` covers them. */
class LedgerTestsBridgeTest {

    @Test
    void stage1ScenariosPass() {
        assertEquals(0, LedgerTests.runAll(), "see PASS/FAIL lines in the test output");
    }
}
