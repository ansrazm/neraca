package dev.azmcode.ledger.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class TransferApiTest {

    @Autowired
    MockMvc mvc;

    // Beans are singletons shared across tests, so each test uses its own account ids and keys.

    private void open(String id, String balance) throws Exception {
        mvc.perform(post("/accounts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"" + id + "\",\"openingBalance\":" + balance + ",\"currency\":\"IDR\"}"))
                .andExpect(status().isCreated());
    }

    private ResultActions transfer(String key, String from, String to, String amount) throws Exception {
        var req = post("/transfers").contentType(MediaType.APPLICATION_JSON)
                .content("{\"fromAccountId\":\"" + from + "\",\"toAccountId\":\"" + to
                        + "\",\"amount\":" + amount + ",\"currency\":\"IDR\"}");
        if (key != null) {
            req.header("Idempotency-Key", key);
        }
        return mvc.perform(req);
    }

    private void assertBalance(String id, double expected) throws Exception {
        mvc.perform(get("/accounts/" + id)).andExpect(jsonPath("$.balance").value(expected));
    }

    @Test
    void movesMoneyAndWritesDoubleEntries() throws Exception {
        open("tr1-a", "1000.00");
        open("tr1-b", "0");

        transfer("tr1-key", "tr1-a", "tr1-b", "250.00")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.idempotencyKey").value("tr1-key"))
                .andExpect(jsonPath("$.amount").value(250.0));

        assertBalance("tr1-a", 750.0);
        assertBalance("tr1-b", 250.0);
        mvc.perform(get("/accounts/tr1-a/entries"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("DEBIT"))
                .andExpect(jsonPath("$[0].balanceAfter").value(750.0));
        mvc.perform(get("/accounts/tr1-b/entries"))
                .andExpect(jsonPath("$[0].type").value("CREDIT"));
    }

    @Test
    void replayWithSameKeyReturnsOriginalAndMovesMoneyOnce() throws Exception {
        open("tr2-a", "1000.00");
        open("tr2-b", "0");

        String first = transfer("tr2-key", "tr2-a", "tr2-b", "100.00")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String replay = transfer("tr2-key", "tr2-a", "tr2-b", "100.00")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertEquals((String) JsonPath.read(first, "$.id"), JsonPath.read(replay, "$.id"));
        assertBalance("tr2-a", 900.0);
        assertBalance("tr2-b", 100.0);
        mvc.perform(get("/accounts/tr2-a/entries")).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void sameKeyWithDifferentPayloadIsConflict() throws Exception {
        open("tr3-a", "1000.00");
        open("tr3-b", "0");

        transfer("tr3-key", "tr3-a", "tr3-b", "100.00").andExpect(status().isCreated());
        transfer("tr3-key", "tr3-a", "tr3-b", "200.00").andExpect(status().isConflict());

        assertBalance("tr3-a", 900.0);
    }

    @Test
    void insufficientFundsIs422AndLeavesBalancesUntouched() throws Exception {
        open("tr4-a", "100.00");
        open("tr4-b", "0");

        transfer("tr4-key", "tr4-a", "tr4-b", "100.01").andExpect(status().isUnprocessableEntity());

        assertBalance("tr4-a", 100.0);
        assertBalance("tr4-b", 0.0);
        mvc.perform(get("/accounts/tr4-a/entries")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void missingOrBlankIdempotencyKeyIsRejected() throws Exception {
        open("tr5-a", "100.00");
        open("tr5-b", "0");

        transfer(null, "tr5-a", "tr5-b", "10.00").andExpect(status().isBadRequest());
        transfer(" ", "tr5-a", "tr5-b", "10.00").andExpect(status().isBadRequest());
        assertBalance("tr5-a", 100.0);
    }

    @Test
    void unknownAccountIs404() throws Exception {
        open("tr6-a", "100.00");

        transfer("tr6-key", "tr6-a", "tr6-nope", "10.00").andExpect(status().isNotFound());
        assertBalance("tr6-a", 100.0);
    }

    @Test
    void rejectsInvalidTransfers() throws Exception {
        open("tr7-a", "100.00");
        open("tr7-b", "0");

        transfer("tr7-k1", "tr7-a", "tr7-a", "10.00").andExpect(status().isBadRequest()); // same account
        transfer("tr7-k2", "tr7-a", "tr7-b", "0").andExpect(status().isBadRequest());     // not positive
        transfer("tr7-k3", "tr7-a", "tr7-b", "-5").andExpect(status().isBadRequest());    // negative
        transfer("tr7-k4", "tr7-a", "tr7-b", "1.234").andExpect(status().isBadRequest()); // sub-cent
        mvc.perform(post("/transfers").header("Idempotency-Key", "tr7-k5")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"toAccountId\":\"tr7-b\"}"))
                .andExpect(status().isBadRequest());                                      // missing fields
        assertBalance("tr7-a", 100.0);
    }
}
