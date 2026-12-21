package com.fincore.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class Dtos {
    public record RegisterRequest(
        @NotBlank @Email String email,
        @NotBlank String fullName,
        @NotBlank @Size(min = 6) String password
    ) {}

    public record LoginRequest(
        @NotBlank @Email String email,
        @NotBlank String password
    ) {}

    public record AuthResponse(
        String token,
        UUID userId,
        String email,
        String fullName,
        String role
    ) {}

    public record CreateAccountRequest(
        @NotBlank String accountType,
        @DecimalMin("0.00") BigDecimal initialDeposit,
        @DecimalMin("100.00") BigDecimal dailyLimit
    ) {}

    public record AccountDto(
        UUID id,
        String accountNumber,
        String accountType,
        BigDecimal balance,
        BigDecimal dailyLimit,
        String status,
        String currency,
        Instant createdAt
    ) {}

    public record TransferRequest(
        @NotNull UUID sourceAccountId,
        @NotBlank String destinationAccountNumber,
        @NotNull @DecimalMin("0.01") BigDecimal amount,
        String description,
        String idempotencyKey
    ) {}

    public record TransactionDto(
        UUID id,
        String referenceCode,
        UUID sourceAccountId,
        UUID destinationAccountId,
        BigDecimal amount,
        String currency,
        String status,
        String sagaState,
        String description,
        String idempotencyKey,
        boolean idempotentReplay,
        Instant createdAt
    ) {}

    public record CreateBeneficiaryRequest(
        @NotBlank String name,
        @NotBlank String accountNumber,
        @NotBlank String nickname
    ) {}

    public record ReconciliationReport(
        boolean balanced,
        int accountsChecked,
        int mismatchesFound,
        BigDecimal totalDebits,
        BigDecimal totalCredits,
        List<AccountMismatch> mismatches,
        Instant checkedAt
    ) {}

    public record AccountMismatch(
        UUID accountId,
        String accountNumber,
        BigDecimal storedBalance,
        BigDecimal ledgerComputedBalance
    ) {}
}
