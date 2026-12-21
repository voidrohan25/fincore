package com.fincore.controller;

import com.fincore.domain.BankAccount;
import com.fincore.dto.Dtos.*;
import com.fincore.repository.BankAccountRepository;
import com.fincore.repository.BankTransactionRepository;
import com.fincore.security.JwtService.JwtClaims;
import com.fincore.service.TransferService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {
    private final TransferService transferService;
    private final BankTransactionRepository transactionRepository;
    private final BankAccountRepository accountRepository;

    public TransactionController(
            TransferService transferService,
            BankTransactionRepository transactionRepository,
            BankAccountRepository accountRepository) {
        this.transferService = transferService;
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
    }

    @PostMapping("/transfer")
    public TransactionDto transfer(
            @AuthenticationPrincipal JwtClaims claims,
            @RequestHeader(value = "Idempotency-Key", required = false) String headerKey,
            @Valid @RequestBody TransferRequest req) {
        String key = (req.idempotencyKey() != null && !req.idempotencyKey().isBlank()) ? req.idempotencyKey() : headerKey;
        TransferRequest normalized = new TransferRequest(
                req.sourceAccountId(), req.destinationAccountNumber(), req.amount(), req.description(), key);
        return transferService.executeTransfer(claims.userId(), claims.email(), normalized);
    }

    @GetMapping("/account/{accountId}")
    public List<TransactionDto> accountTransactions(@AuthenticationPrincipal JwtClaims claims, @PathVariable UUID accountId) {
        BankAccount acc = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        if (!acc.getOwner().getId().equals(claims.userId()) && !"ROLE_ADMIN".equals(claims.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }
        return transactionRepository
                .findBySourceAccountIdOrDestinationAccountIdOrderByCreatedAtDesc(accountId, accountId)
                .stream()
                .map(tx -> TransferService.toDto(tx, false))
                .toList();
    }
}
