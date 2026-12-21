package com.richcomes.garage.billing.controller;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Map;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="richcomes.independent.billing.enabled", havingValue="true")
@RequestMapping("/api/v1/billing/ledger")
public class CashLedgerController {
    private final JdbcTemplate jdbc;
    public CashLedgerController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @GetMapping
    public List<Map<String,Object>> list(@RequestParam(defaultValue="0") int page,
                                        @RequestParam(defaultValue="50") int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid ledger pagination");
        }
        return jdbc.queryForList("""
                SELECT id,payment_id,invoice_id,entry_type,amount,payment_method,created_at,created_by
                FROM garage.cash_ledger_entries ORDER BY id DESC LIMIT ? OFFSET ?
                """, size, (long)page * size);
    }
}
