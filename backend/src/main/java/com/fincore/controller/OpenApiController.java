package com.fincore.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/docs")
public class OpenApiController {
    @GetMapping("/openapi.json")
    public Map<String, Object> spec() {
        return Map.of(
            "openapi", "3.0.3",
            "info", Map.of(
                "title", "FinCore Distributed Banking & Ledger API",
                "version", "1.0.0",
                "description", "Double-entry ledger, idempotent transfers, Saga workflows, fraud detection, and reconciliation."
            ),
            "paths", Map.of(
                "/api/auth/register", Map.of("post", Map.of("summary", "Register user and provision checking account")),
                "/api/auth/login", Map.of("post", Map.of("summary", "Authenticate and issue JWT")),
                "/api/accounts", Map.of("get", Map.of("summary", "List user accounts"), "post", Map.of("summary", "Open new account")),
                "/api/accounts/{id}/ledger", Map.of("get", Map.of("summary", "Get immutable double-entry ledger entries")),
                "/api/accounts/{id}/statement.csv", Map.of("get", Map.of("summary", "Download CSV statement")),
                "/api/transactions/transfer", Map.of("post", Map.of("summary", "Execute idempotent, locked, saga-backed transfer")),
                "/api/admin/reconcile", Map.of("post", Map.of("summary", "Verify double-entry ledger invariants")),
                "/api/admin/fraud-alerts", Map.of("get", Map.of("summary", "List fraud alerts"))
            )
        );
    }
}
