package dev.azmcode.ledger.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class AccountApiTest {

    @Autowired
    MockMvc mvc;

    // Beans are singletons shared across tests, so each test uses its own account ids.

    private ResultActions create(String json) throws Exception {
        return mvc.perform(post("/accounts").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void createsAccountAndReadsItBack() throws Exception {
        create("""
                {"id":"api-a1","openingBalance":1000000.50,"currency":"IDR"}""")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/accounts/api-a1"))
                .andExpect(jsonPath("$.id").value("api-a1"))
                .andExpect(jsonPath("$.balance").value(1000000.50))
                .andExpect(jsonPath("$.currency").value("IDR"));

        mvc.perform(get("/accounts/api-a1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(1000000.50));
    }

    @Test
    void duplicateIdIsConflictAndKeepsOriginalBalance() throws Exception {
        create("""
                {"id":"api-dup","openingBalance":100,"currency":"IDR"}""").andExpect(status().isCreated());
        create("""
                {"id":"api-dup","openingBalance":999,"currency":"IDR"}""").andExpect(status().isConflict());

        mvc.perform(get("/accounts/api-dup")).andExpect(jsonPath("$.balance").value(100.0));
    }

    @Test
    void unknownAccountIs404() throws Exception {
        mvc.perform(get("/accounts/api-missing")).andExpect(status().isNotFound());
        mvc.perform(get("/accounts/api-missing/entries")).andExpect(status().isNotFound());
    }

    @Test
    void rejectsInvalidInput() throws Exception {
        create("""
                {"id":"api-x","openingBalance":10.123,"currency":"IDR"}""").andExpect(status().isBadRequest());
        create("""
                {"id":"api-x","openingBalance":-5,"currency":"IDR"}""").andExpect(status().isBadRequest());
        create("""
                {"id":"api-x","openingBalance":5,"currency":"idr"}""").andExpect(status().isBadRequest());
        create("""
                {"id":"bad id!","openingBalance":5,"currency":"IDR"}""").andExpect(status().isBadRequest());
        create("""
                {"openingBalance":5,"currency":"IDR"}""").andExpect(status().isBadRequest());
        create("not json").andExpect(status().isBadRequest());
    }

    @Test
    void newAccountHasNoEntries() throws Exception {
        create("""
                {"id":"api-e1","openingBalance":0,"currency":"IDR"}""").andExpect(status().isCreated());
        mvc.perform(get("/accounts/api-e1/entries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }
}
