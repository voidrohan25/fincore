package com.fincore.service;

import com.fincore.domain.BankAccount;
import com.fincore.domain.LedgerEntry;
import com.fincore.dto.Dtos.AccountMismatch;
import com.fincore.dto.Dtos.ReconciliationReport;
import com.fincore.repository.BankAccountRepository;
import com.fincore.repository.LedgerEntryRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class ReconciliationService {
    private final BankAccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public ReconciliationService(BankAccountRepository accountRepository, LedgerEntryRepository ledgerEntryRepository) {
        this.accountRepository = accountRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    public ReconciliationReport reconcileAll() {
        List<BankAccount> accounts = accountRepository.findAll();
        List<LedgerEntry> allEntries = ledgerEntryRepository.findAll();

        BigDecimal totalDebits = allEntries.stream()
                .filter(e -> "DEBIT".equals(e.getEntryType()))
                .map(LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalCredits = allEntries.stream()
                .filter(e -> "CREDIT".equals(e.getEntryType()))
                .map(LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<AccountMismatch> mismatches = new ArrayList<>();
        for (BankAccount acc : accounts) {
            BigDecimal computed = allEntries.stream()
                    .filter(e -> e.getAccountId().equals(acc.getId()))
                    .map(e -> "CREDIT".equals(e.getEntryType()) ? e.getAmount() : e.getAmount().negate())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            if (computed.compareTo(acc.getBalance()) != 0) {
                mismatches.add(new AccountMismatch(acc.getId(), acc.getAccountNumber(), acc.getBalance(), computed));
            }
        }

        boolean balanced = mismatches.isEmpty() && totalDebits.compareTo(totalCredits) == 0;
        return new ReconciliationReport(
                balanced,
                accounts.size(),
                mismatches.size(),
                totalDebits,
                totalCredits,
                mismatches,
                Instant.now()
        );
    }
}
