package com.fincore.controller;

import com.fincore.domain.*;
import com.fincore.dto.Dtos.*;
import com.fincore.repository.*;
import com.fincore.security.JwtService.JwtClaims;
import com.fincore.service.AuditService;
import com.fincore.service.CircuitBreakerService;
import com.fincore.service.ReconciliationService;
import com.fincore.service.TransferService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final BankTransactionRepository transactionRepository;
    private final FraudAlertRepository fraudAlertRepository;
    private final BankAccountRepository accountRepository;
    private final AuditLogRepository auditLogRepository;
    private final ReconciliationService reconciliationService;
    private final CircuitBreakerService circuitBreakerService;
    private final AuditService auditService;

    public AdminController(
            BankTransactionRepository transactionRepository,
            FraudAlertRepository fraudAlertRepository,
            BankAccountRepository accountRepository,
            AuditLogRepository auditLogRepository,
            ReconciliationService reconciliationService,
            CircuitBreakerService circuitBreakerService,
            AuditService auditService) {
        this.transactionRepository = transactionRepository;
        this.fraudAlertRepository = fraudAlertRepository;
        this.accountRepository = accountRepository;
        this.auditLogRepository = auditLogRepository;
        this.reconciliationService = reconciliationService;
        this.circuitBreakerService = circuitBreakerService;
        this.auditService = auditService;
    }

    @GetMapping("/transactions")
    public List<TransactionDto> allTransactions() {
        return transactionRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(tx -> TransferService.toDto(tx, false))
                .toList();
    }

    @GetMapping("/accounts")
    public List<AccountDto> allAccounts() {
        return accountRepository.findAll().stream().map(AccountController::toDto).toList();
    }

    @PatchMapping("/accounts/{id}/status")
    public AccountDto updateAccountStatus(
            @AuthenticationPrincipal JwtClaims claims,
            @PathVariable UUID id,
            @RequestBody Map<String, String> body) {
        BankAccount acc = accountRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        String status = body.getOrDefault("status", "ACTIVE").toUpperCase();
        acc.setStatus(status);
        acc = accountRepository.save(acc);
        auditService.record(claims.email(), "ACCOUNT_STATUS_CHANGED", "ACCOUNT", id.toString(), "Status set to " + status);
        return AccountController.toDto(acc);
    }

    @GetMapping("/fraud-alerts")
    public List<FraudAlert> fraudAlerts() {
        return fraudAlertRepository.findAllByOrderByCreatedAtDesc();
    }

    @PatchMapping("/fraud-alerts/{id}/review")
    public FraudAlert reviewAlert(
            @AuthenticationPrincipal JwtClaims claims,
            @PathVariable UUID id,
            @RequestBody Map<String, String> body) {
        FraudAlert alert = fraudAlertRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Alert not found"));
        String status = body.getOrDefault("status", "REVIEWED_SAFE");
        alert.setStatus(status);
        alert = fraudAlertRepository.save(alert);
        auditService.record(claims.email(), "FRAUD_ALERT_REVIEWED", "FRAUD_ALERT", id.toString(), "Marked " + status);
        return alert;
    }

    @GetMapping("/audit-logs")
    public List<AuditLog> auditLogs() {
        return auditLogRepository.findTop100ByOrderByCreatedAtDesc();
    }

    @PostMapping("/reconcile")
    public ReconciliationReport reconcile(@AuthenticationPrincipal JwtClaims claims) {
        ReconciliationReport report = reconciliationService.reconcileAll();
        auditService.record(claims.email(), "LEDGER_RECONCILIATION", "SYSTEM", "ALL",
                "Balanced=" + report.balanced() + ", accounts=" + report.accountsChecked());
        return report;
    }

    @GetMapping("/circuit-breakers")
    public Map<String, String> circuitBreakers() {
        return circuitBreakerService.snapshotStates();
    }
}
