package com.richcomes.garage.billing.controller;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PaymentRegisterController {
    private final JdbcTemplate db;
    public PaymentRegisterController(JdbcTemplate db) { this.db=db; }

    @GetMapping("/api/v1/billing/payments")
    public List<Map<String,Object>> list() {
        return db.queryForList("""
            SELECT id,invoice_id AS "invoiceId", payment_date AS "paymentDate",
                amount, payment_method AS "paymentMethod", reference_no AS "referenceNo", notes
            FROM garage.payments ORDER BY id DESC
            """);
    }
}
