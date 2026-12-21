package com.fincore.service;

import com.fincore.domain.*;
import com.fincore.dto.Dtos.*;
import com.fincore.repository.*;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class TransferService {
    private final BankAccountRepository accountRepository;
    private final BankTransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final IdempotencyRecordRepository idempotencyRepository;
    private final FraudDetectionService fraudService;
    private final AuditService auditService;
    private final NotificationService notificationService;
    private final TransactionEventPublisher eventPublisher;
    private final Counter completedCounter;
    private final Counter failedCounter;

    public TransferService(
            BankAccountRepository accountRepository,
            BankTransactionRepository transactionRepository,
            LedgerEntryRepository ledgerEntryRepository,
            IdempotencyRecordRepository idempotencyRepository,
            FraudDetectionService fraudService,
            AuditService auditService,
            NotificationService notificationService,
            TransactionEventPublisher eventPublisher,
            MeterRegistry meterRegistry) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.idempotencyRepository = idempotencyRepository;
        this.fraudService = fraudService;
        this.auditService = auditService;
        this.notificationService = notificationService;
        this.eventPublisher = eventPublisher;
        this.completedCounter = meterRegistry.counter("fincore.transfers.completed");
        this.failedCounter = meterRegistry.counter("fincore.transfers.failed");
    }

    @Transactional
    public TransactionDto executeTransfer(UUID actorUserId, String actorEmail, TransferRequest req) {
        if (req.idempotencyKey() != null && !req.idempotencyKey().isBlank()) {
            Optional<IdempotencyRecord> existing = idempotencyRepository.findById(req.idempotencyKey());
            if (existing.isPresent()) {
                BankTransaction prev = transactionRepository.findById(existing.get().getTransactionId())
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Transaction not found"));
                return toDto(prev, true);
            }
        }

        UUID destId = accountRepository.findIdByAccountNumber(req.destinationAccountNumber())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Destination account not found"));

        if (req.sourceAccountId().equals(destId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot transfer to the same account");
        }

        // Deadlock-free deterministic lock ordering by UUID before loading entities
        UUID firstId = req.sourceAccountId().compareTo(destId) < 0 ? req.sourceAccountId() : destId;
        UUID secondId = firstId.equals(req.sourceAccountId()) ? destId : req.sourceAccountId();

        BankAccount firstLocked = accountRepository.findByIdForUpdate(firstId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        BankAccount secondLocked = accountRepository.findByIdForUpdate(secondId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));

        BankAccount source = firstLocked.getId().equals(req.sourceAccountId()) ? firstLocked : secondLocked;
        BankAccount dest = firstLocked.getId().equals(destId) ? firstLocked : secondLocked;

        if (!source.getOwner().getId().equals(actorUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not own the source account");
        }
        if (!"ACTIVE".equals(source.getStatus()) || !"ACTIVE".equals(dest.getStatus())) {
            failedCounter.increment();
            throw new ResponseStatusException(HttpStatus.CONFLICT, "One of the accounts is not ACTIVE");
        }
        if (req.amount().compareTo(source.getDailyLimit()) > 0) {
            failedCounter.increment();
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Transfer exceeds account daily limit");
        }
        if (source.getBalance().compareTo(req.amount()) < 0) {
            failedCounter.increment();
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Insufficient balance");
        }

        // Saga Step 1: INITIATED
        BankTransaction tx = new BankTransaction();
        tx.setReferenceCode("TXN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        tx.setSourceAccountId(source.getId());
        tx.setDestinationAccountId(dest.getId());
        tx.setAmount(req.amount());
        tx.setCurrency(source.getCurrency());
        tx.setStatus("INITIATED");
        tx.setSagaState("INITIATED");
        tx.setDescription(req.description() != null ? req.description() : "Account transfer");
        tx.setIdempotencyKey(req.idempotencyKey());
        tx = transactionRepository.save(tx);

        // Fraud Evaluation
        FraudDetectionService.FraudAssessment fraud = fraudService.evaluate(source, tx);
        if (fraud.blockTransfer()) {
            tx.setStatus("FLAGGED");
            tx.setSagaState("BLOCKED_BY_FRAUD");
            transactionRepository.save(tx);
            auditService.record(actorEmail, "TRANSFER_BLOCKED", "TRANSACTION", tx.getId().toString(),
                    "Blocked by fraud engine: " + fraud.reason());
            notificationService.notifyUser(actorUserId, "Transfer Flagged",
                    "Transfer " + tx.getReferenceCode() + " was blocked for security review: " + fraud.reason(), "ALERT");
            failedCounter.increment();
            return toDto(tx, false);
        }

        // Saga Step 2: DEBIT_RESERVED
        BigDecimal newSourceBalance = source.getBalance().subtract(req.amount());
        source.setBalance(newSourceBalance);
        tx.setSagaState("DEBIT_RESERVED");
        accountRepository.save(source);

        // Saga Step 3: CREDIT_APPLIED (with compensating rollback on failure)
        try {
            BigDecimal newDestBalance = dest.getBalance().add(req.amount());
            dest.setBalance(newDestBalance);
            accountRepository.save(dest);

            // Balanced Double-Entry Ledger
            UUID journalId = UUID.randomUUID();
            LedgerEntry debit = new LedgerEntry();
            debit.setJournalId(journalId);
            debit.setTransactionId(tx.getId());
            debit.setAccountId(source.getId());
            debit.setEntryType("DEBIT");
            debit.setAmount(req.amount());
            debit.setBalanceAfter(newSourceBalance);
            debit.setDescription("Transfer to " + dest.getAccountNumber());

            LedgerEntry credit = new LedgerEntry();
            credit.setJournalId(journalId);
            credit.setTransactionId(tx.getId());
            credit.setAccountId(dest.getId());
            credit.setEntryType("CREDIT");
            credit.setAmount(req.amount());
            credit.setBalanceAfter(newDestBalance);
            credit.setDescription("Transfer from " + source.getAccountNumber());

            ledgerEntryRepository.save(debit);
            ledgerEntryRepository.save(credit);

            tx.setStatus("COMPLETED");
            tx.setSagaState("COMPLETED");
            tx = transactionRepository.save(tx);
        } catch (Exception ex) {
            // Saga compensating action
            source.setBalance(source.getBalance().add(req.amount()));
            accountRepository.save(source);
            tx.setStatus("COMPENSATED");
            tx.setSagaState("COMPENSATED_ON_ERROR");
            transactionRepository.save(tx);
            failedCounter.increment();
            throw ex;
        }

        if (req.idempotencyKey() != null && !req.idempotencyKey().isBlank()) {
            IdempotencyRecord record = new IdempotencyRecord();
            record.setKey(req.idempotencyKey());
            record.setUserId(actorUserId);
            record.setTransactionId(tx.getId());
            record.setResponsePayload(tx.getReferenceCode());
            idempotencyRepository.save(record);
        }

        auditService.record(actorEmail, "TRANSFER_COMPLETED", "TRANSACTION", tx.getId().toString(),
                "Transferred " + req.amount() + " from " + source.getAccountNumber() + " to " + dest.getAccountNumber());

        notificationService.notifyUser(source.getOwner().getId(), "Transfer Sent",
                "Sent $" + req.amount() + " to " + dest.getAccountNumber() + " (" + tx.getReferenceCode() + ")", "INFO");
        if (!dest.getOwner().getId().equals(source.getOwner().getId())) {
            notificationService.notifyUser(dest.getOwner().getId(), "Transfer Received",
                    "Received $" + req.amount() + " from " + source.getAccountNumber() + " (" + tx.getReferenceCode() + ")", "INFO");
        }

        eventPublisher.publish(new TransactionEventPublisher.TransactionCompletedEvent(
                tx.getId(), tx.getReferenceCode(), source.getId(), dest.getId(), req.amount(), tx.getStatus(), Instant.now()));

        completedCounter.increment();
        return toDto(tx, false);
    }

    public static TransactionDto toDto(BankTransaction tx, boolean replay) {
        return new TransactionDto(
                tx.getId(), tx.getReferenceCode(), tx.getSourceAccountId(), tx.getDestinationAccountId(),
                tx.getAmount(), tx.getCurrency(), tx.getStatus(), tx.getSagaState(),
                tx.getDescription(), tx.getIdempotencyKey(), replay, tx.getCreatedAt()
        );
    }
}
