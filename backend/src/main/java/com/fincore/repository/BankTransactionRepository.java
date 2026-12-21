package com.fincore.repository;

import com.fincore.domain.BankTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, UUID> {
    List<BankTransaction> findBySourceAccountIdOrDestinationAccountIdOrderByCreatedAtDesc(UUID sourceId, UUID destId);
    long countBySourceAccountIdAndCreatedAtAfter(UUID sourceAccountId, Instant since);
    List<BankTransaction> findAllByOrderByCreatedAtDesc();
}
