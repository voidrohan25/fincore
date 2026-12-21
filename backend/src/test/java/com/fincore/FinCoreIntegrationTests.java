package com.fincore;

import com.fincore.domain.BankAccount;
import com.fincore.domain.User;
import com.fincore.dto.Dtos.*;
import com.fincore.repository.BankAccountRepository;
import com.fincore.repository.FraudAlertRepository;
import com.fincore.repository.UserRepository;
import com.fincore.service.ReconciliationService;
import com.fincore.service.TransferService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class FinCoreIntegrationTests {

    @Autowired private UserRepository userRepository;
    @Autowired private BankAccountRepository accountRepository;
    @Autowired private FraudAlertRepository fraudAlertRepository;
    @Autowired private TransferService transferService;
    @Autowired private ReconciliationService reconciliationService;

    @Test
    void idempotentTransferDoesNotDoubleCharge() {
        User alice = userRepository.findByEmail("alice@fincore.io").orElseThrow();
        BankAccount aliceAcc = accountRepository.findByOwnerId(alice.getId()).stream()
                .filter(a -> "CHECKING".equals(a.getAccountType())).findFirst().orElseThrow();
        BankAccount bobAcc = accountRepository.findByAccountNumber("FC-1002-0001").orElseThrow();

        BigDecimal aliceBefore = aliceAcc.getBalance();
        BigDecimal bobBefore = bobAcc.getBalance();
        String key = "idem-" + UUID.randomUUID();

        TransactionDto first = transferService.executeTransfer(
                alice.getId(), alice.getEmail(),
                new TransferRequest(aliceAcc.getId(), bobAcc.getAccountNumber(), new BigDecimal("100.00"), "Idem test", key));
        assertFalse(first.idempotentReplay());
        assertEquals("COMPLETED", first.status());

        TransactionDto retry = transferService.executeTransfer(
                alice.getId(), alice.getEmail(),
                new TransferRequest(aliceAcc.getId(), bobAcc.getAccountNumber(), new BigDecimal("100.00"), "Idem test", key));
        assertTrue(retry.idempotentReplay());
        assertEquals(first.id(), retry.id());

        BigDecimal aliceAfter = accountRepository.findById(aliceAcc.getId()).orElseThrow().getBalance();
        BigDecimal bobAfter = accountRepository.findById(bobAcc.getId()).orElseThrow().getBalance();
        assertEquals(0, aliceBefore.subtract(new BigDecimal("100.00")).compareTo(aliceAfter));
        assertEquals(0, bobBefore.add(new BigDecimal("100.00")).compareTo(bobAfter));
    }

    @Test
    void concurrentBidirectionalTransfersConserveMoneyAndReconcile() throws Exception {
        User alice = userRepository.findByEmail("alice@fincore.io").orElseThrow();
        User bob = userRepository.findByEmail("bob@fincore.io").orElseThrow();
        BankAccount aliceAcc = accountRepository.findByOwnerId(alice.getId()).stream()
                .filter(a -> "SAVINGS".equals(a.getAccountType())).findFirst().orElseThrow();
        BankAccount bobAcc = accountRepository.findByOwnerId(bob.getId()).stream()
                .filter(a -> "CHECKING".equals(a.getAccountType())).findFirst().orElseThrow();

        BigDecimal combinedBefore = aliceAcc.getBalance().add(bobAcc.getBalance());

        int threads = 12;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            final int idx = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                if (idx % 2 == 0) {
                    transferService.executeTransfer(alice.getId(), alice.getEmail(),
                            new TransferRequest(aliceAcc.getId(), bobAcc.getAccountNumber(), new BigDecimal("25.00"), "Concurrent A->B", null));
                } else {
                    transferService.executeTransfer(bob.getId(), bob.getEmail(),
                            new TransferRequest(bobAcc.getId(), aliceAcc.getAccountNumber(), new BigDecimal("15.00"), "Concurrent B->A", null));
                }
                return true;
            }));
        }

        assertTrue(ready.await(5, TimeUnit.SECONDS));
        start.countDown();

        for (Future<Boolean> f : futures) {
            assertTrue(f.get(15, TimeUnit.SECONDS));
        }
        pool.shutdown();

        BigDecimal aliceAfter = accountRepository.findById(aliceAcc.getId()).orElseThrow().getBalance();
        BigDecimal bobAfter = accountRepository.findById(bobAcc.getId()).orElseThrow().getBalance();
        assertEquals(0, combinedBefore.compareTo(aliceAfter.add(bobAfter)), "Total money must be strictly conserved");

        ReconciliationReport report = reconciliationService.reconcileAll();
        assertTrue(report.balanced(), "Double-entry ledger must reconcile with zero mismatches");
        assertEquals(0, report.mismatchesFound());
    }

    @Test
    void highValueTransferTriggersFraudAlert() {
        User alice = userRepository.findByEmail("alice@fincore.io").orElseThrow();
        BankAccount aliceAcc = accountRepository.findByOwnerId(alice.getId()).stream()
                .filter(a -> "SAVINGS".equals(a.getAccountType())).findFirst().orElseThrow();
        BankAccount bobAcc = accountRepository.findByAccountNumber("FC-1002-0001").orElseThrow();

        long alertsBefore = fraudAlertRepository.count();
        TransactionDto tx = transferService.executeTransfer(
                alice.getId(), alice.getEmail(),
                new TransferRequest(aliceAcc.getId(), bobAcc.getAccountNumber(), new BigDecimal("12000.00"), "Large wire", null));

        assertNotNull(tx.id());
        assertTrue(fraudAlertRepository.count() > alertsBefore, "Fraud alert should be generated for >= 10000 transfer");
    }
}
