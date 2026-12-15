package dev.azmcode.ledger.web;

import dev.azmcode.ledger.domain.Account;
import dev.azmcode.ledger.domain.Money;
import dev.azmcode.ledger.service.AccountService;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/accounts")
public class AccountController {

    private static final Pattern ID_PATTERN = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private final AccountService accounts;

    public AccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping
    public ResponseEntity<AccountResponse> create(@RequestBody CreateAccountRequest req) {
        if (req.id() == null || !ID_PATTERN.matcher(req.id()).matches()) {
            throw new IllegalArgumentException("id is required: 1-64 chars of letters, digits, '_' or '-'");
        }
        if (req.openingBalance() == null) {
            throw new IllegalArgumentException("openingBalance is required");
        }
        if (req.currency() == null) {
            throw new IllegalArgumentException("currency is required");
        }
        Account account = accounts.open(req.id(), new Money(req.openingBalance(), req.currency()));
        var location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(account.id()).toUri();
        return ResponseEntity.created(location).body(AccountResponse.from(account));
    }

    @GetMapping("/{id}")
    public AccountResponse get(@PathVariable String id) {
        return AccountResponse.from(accounts.get(id));
    }

    @GetMapping("/{id}/entries")
    public List<LedgerEntryResponse> entries(@PathVariable String id) {
        return accounts.entries(id).stream().map(LedgerEntryResponse::from).toList();
    }
}
