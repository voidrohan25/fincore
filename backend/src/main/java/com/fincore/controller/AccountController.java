package com.fincore.controller;

import com.fincore.domain.BankAccount;
import com.fincore.domain.Beneficiary;
import com.fincore.domain.LedgerEntry;
import com.fincore.domain.User;
import com.fincore.dto.Dtos.*;
import com.fincore.repository.BankAccountRepository;
import com.fincore.repository.BeneficiaryRepository;
import com.fincore.repository.LedgerEntryRepository;
import com.fincore.repository.UserRepository;
import com.fincore.security.JwtService.JwtClaims;
import com.fincore.service.AuditService;
import com.fincore.service.DataSeeder;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class AccountController {
    private final BankAccountRepository accountRepository;
    private final UserRepository userRepository;
    private final LedgerEntryRepository ledgerRepository;
    private final BeneficiaryRepository beneficiaryRepository;
    private final AuditService auditService;
    private final DataSeeder dataSeeder;

    public AccountController(
            BankAccountRepository accountRepository,
            UserRepository userRepository,
            LedgerEntryRepository ledgerRepository,
            BeneficiaryRepository beneficiaryRepository,
            AuditService auditService,
            DataSeeder dataSeeder) {
        this.accountRepository = accountRepository;
        this.userRepository = userRepository;
        this.ledgerRepository = ledgerRepository;
        this.beneficiaryRepository = beneficiaryRepository;
        this.auditService = auditService;
        this.dataSeeder = dataSeeder;
    }

    @GetMapping("/accounts")
    public List<AccountDto> listMyAccounts(@AuthenticationPrincipal JwtClaims claims) {
        return accountRepository.findByOwnerId(claims.userId()).stream()
                .map(AccountController::toDto)
                .toList();
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    public AccountDto createAccount(@AuthenticationPrincipal JwtClaims claims, @Valid @RequestBody CreateAccountRequest req) {
        User owner = userRepository.findById(claims.userId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

        BankAccount acc = new BankAccount();
        acc.setOwner(owner);
        acc.setAccountNumber("FC-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        acc.setAccountType(req.accountType().toUpperCase());
        acc.setBalance(BigDecimal.ZERO);
        if (req.dailyLimit() != null) {
            acc.setDailyLimit(req.dailyLimit());
        }
        acc = accountRepository.save(acc);

        if (req.initialDeposit() != null && req.initialDeposit().compareTo(BigDecimal.ZERO) > 0) {
            BankAccount treasury = accountRepository.findByAccountNumber("FC-TREASURY-0001")
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Treasury missing"));
            dataSeeder.fundFromTreasury(treasury, acc, req.initialDeposit(), "Initial Account Funding");
        }

        auditService.record(claims.email(), "ACCOUNT_CREATED", "ACCOUNT", acc.getId().toString(),
                "Created " + acc.getAccountType() + " account " + acc.getAccountNumber());
        return toDto(accountRepository.findById(acc.getId()).orElse(acc));
    }

    @GetMapping("/accounts/{id}/ledger")
    public List<LedgerEntry> accountLedger(@AuthenticationPrincipal JwtClaims claims, @PathVariable UUID id) {
        BankAccount acc = accountRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        if (!acc.getOwner().getId().equals(claims.userId()) && !"ROLE_ADMIN".equals(claims.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }
        return ledgerRepository.findByAccountIdOrderByCreatedAtDesc(id);
    }

    @GetMapping("/accounts/{id}/statement.csv")
    public ResponseEntity<String> downloadStatement(@AuthenticationPrincipal JwtClaims claims, @PathVariable UUID id) {
        BankAccount acc = accountRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        if (!acc.getOwner().getId().equals(claims.userId()) && !"ROLE_ADMIN".equals(claims.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }
        List<LedgerEntry> entries = ledgerRepository.findByAccountIdOrderByCreatedAtDesc(id);
        StringBuilder csv = new StringBuilder("EntryID,JournalID,TransactionID,Type,Amount,BalanceAfter,Description,Timestamp\n");
        for (LedgerEntry e : entries) {
            csv.append(e.getId()).append(',')
               .append(e.getJournalId()).append(',')
               .append(e.getTransactionId()).append(',')
               .append(e.getEntryType()).append(',')
               .append(e.getAmount()).append(',')
               .append(e.getBalanceAfter()).append(',')
               .append('"').append(e.getDescription().replace("\"", "\"\"")).append('"').append(',')
               .append(e.getCreatedAt()).append('\n');
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=statement-" + acc.getAccountNumber() + ".csv")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(csv.toString());
    }

    @GetMapping("/beneficiaries")
    public List<Beneficiary> listBeneficiaries(@AuthenticationPrincipal JwtClaims claims) {
        return beneficiaryRepository.findByOwnerId(claims.userId());
    }

    @PostMapping("/beneficiaries")
    @ResponseStatus(HttpStatus.CREATED)
    public Beneficiary addBeneficiary(@AuthenticationPrincipal JwtClaims claims, @Valid @RequestBody CreateBeneficiaryRequest req) {
        User owner = userRepository.findById(claims.userId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        Beneficiary b = new Beneficiary();
        b.setOwner(owner);
        b.setName(req.name());
        b.setAccountNumber(req.accountNumber());
        b.setNickname(req.nickname());
        return beneficiaryRepository.save(b);
    }

    public static AccountDto toDto(BankAccount a) {
        return new AccountDto(
                a.getId(), a.getAccountNumber(), a.getAccountType(),
                a.getBalance(), a.getDailyLimit(), a.getStatus(),
                a.getCurrency(), a.getCreatedAt()
        );
    }
}
