package com.fincore.service;

import com.fincore.domain.BankAccount;
import com.fincore.domain.LedgerEntry;
import com.fincore.domain.User;
import com.fincore.repository.BankAccountRepository;
import com.fincore.repository.LedgerEntryRepository;
import com.fincore.repository.UserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Component
public class DataSeeder implements CommandLineRunner {
    private final UserRepository userRepository;
    private final BankAccountRepository accountRepository;
    private final LedgerEntryRepository ledgerRepository;
    private final PasswordEncoder passwordEncoder;

    public DataSeeder(
            UserRepository userRepository,
            BankAccountRepository accountRepository,
            LedgerEntryRepository ledgerRepository,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.ledgerRepository = ledgerRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (userRepository.count() > 0) return;

        User admin = createUser("admin@fincore.io", "FinCore Admin", "Admin@123", "ROLE_ADMIN");
        User alice = createUser("alice@fincore.io", "Alice Johnson", "Alice@123", "ROLE_USER");
        User bob = createUser("bob@fincore.io", "Bob Smith", "Bob@123", "ROLE_USER");

        BankAccount treasury = createAccount(admin, "FC-TREASURY-0001", "TREASURY", BigDecimal.ZERO, new BigDecimal("999999999.00"));
        BankAccount aliceChecking = createAccount(alice, "FC-1001-0001", "CHECKING", BigDecimal.ZERO, new BigDecimal("50000.00"));
        BankAccount aliceSavings = createAccount(alice, "FC-1001-0002", "SAVINGS", BigDecimal.ZERO, new BigDecimal("25000.00"));
        BankAccount bobChecking = createAccount(bob, "FC-1002-0001", "CHECKING", BigDecimal.ZERO, new BigDecimal("50000.00"));

        fundFromTreasury(treasury, aliceChecking, new BigDecimal("25000.0000"), "Initial Checking Deposit");
        fundFromTreasury(treasury, aliceSavings, new BigDecimal("40000.0000"), "Initial Savings Deposit");
        fundFromTreasury(treasury, bobChecking, new BigDecimal("18000.0000"), "Initial Checking Deposit");
    }

    private User createUser(String email, String name, String rawPassword, String role) {
        User u = new User();
        u.setEmail(email);
        u.setFullName(name);
        u.setPasswordHash(passwordEncoder.encode(rawPassword));
        u.setRole(role);
        return userRepository.save(u);
    }

    private BankAccount createAccount(User owner, String number, String type, BigDecimal balance, BigDecimal limit) {
        BankAccount acc = new BankAccount();
        acc.setOwner(owner);
        acc.setAccountNumber(number);
        acc.setAccountType(type);
        acc.setBalance(balance);
        acc.setDailyLimit(limit);
        return accountRepository.save(acc);
    }

    public void fundFromTreasury(BankAccount treasury, BankAccount target, BigDecimal amount, String desc) {
        treasury.setBalance(treasury.getBalance().subtract(amount));
        target.setBalance(target.getBalance().add(amount));
        accountRepository.save(treasury);
        accountRepository.save(target);

        UUID journalId = UUID.randomUUID();
        UUID txId = UUID.randomUUID();

        LedgerEntry debit = new LedgerEntry();
        debit.setJournalId(journalId);
        debit.setTransactionId(txId);
        debit.setAccountId(treasury.getId());
        debit.setEntryType("DEBIT");
        debit.setAmount(amount);
        debit.setBalanceAfter(treasury.getBalance());
        debit.setDescription(desc);

        LedgerEntry credit = new LedgerEntry();
        credit.setJournalId(journalId);
        credit.setTransactionId(txId);
        credit.setAccountId(target.getId());
        credit.setEntryType("CREDIT");
        credit.setAmount(amount);
        credit.setBalanceAfter(target.getBalance());
        credit.setDescription(desc);

        ledgerRepository.save(debit);
        ledgerRepository.save(credit);
    }
}
