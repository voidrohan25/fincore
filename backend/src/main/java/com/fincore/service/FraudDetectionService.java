package com.fincore.service;

import com.fincore.domain.BankAccount;
import com.fincore.domain.BankTransaction;
import com.fincore.domain.FraudAlert;
import com.fincore.repository.BankTransactionRepository;
import com.fincore.repository.FraudAlertRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class FraudDetectionService {
    private final BankTransactionRepository transactionRepository;
    private final FraudAlertRepository fraudAlertRepository;
    private final BigDecimal highAmountThreshold;
    private final int velocityWindowSeconds;
    private final int velocityMaxCount;

    public FraudDetectionService(
            BankTransactionRepository transactionRepository,
            FraudAlertRepository fraudAlertRepository,
            @Value("${fincore.fraud.high-amount-threshold:10000.00}") BigDecimal highAmountThreshold,
            @Value("${fincore.fraud.velocity-window-seconds:60}") int velocityWindowSeconds,
            @Value("${fincore.fraud.velocity-max-count:5}") int velocityMaxCount) {
        this.transactionRepository = transactionRepository;
        this.fraudAlertRepository = fraudAlertRepository;
        this.highAmountThreshold = highAmountThreshold;
        this.velocityWindowSeconds = velocityWindowSeconds;
        this.velocityMaxCount = velocityMaxCount;
    }

    public FraudAssessment evaluate(BankAccount source, BankTransaction tx) {
        int score = 0;
        List<String> reasons = new ArrayList<>();

        if (tx.getAmount().compareTo(highAmountThreshold) >= 0) {
            score += 45;
            reasons.add("High-value transfer >= " + highAmountThreshold);
        }

        if (source.getBalance().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal ratio = tx.getAmount().divide(source.getBalance(), 4, RoundingMode.HALF_UP);
            if (ratio.compareTo(new BigDecimal("0.85")) >= 0 && tx.getAmount().compareTo(new BigDecimal("1000")) >= 0) {
                score += 30;
                reasons.add("Account drain pattern (>85% of available balance)");
            }
        }

        Instant windowStart = Instant.now().minusSeconds(velocityWindowSeconds);
        long recentCount = transactionRepository.countBySourceAccountIdAndCreatedAtAfter(source.getId(), windowStart);
        if (recentCount >= velocityMaxCount) {
            score += 35;
            reasons.add("High transfer velocity (" + recentCount + " tx in " + velocityWindowSeconds + "s)");
        }

        if (score >= 40) {
            String severity = score >= 80 ? "CRITICAL" : (score >= 60 ? "HIGH" : "MEDIUM");
            FraudAlert alert = new FraudAlert();
            alert.setTransactionId(tx.getId());
            alert.setAccountId(source.getId());
            alert.setSeverity(severity);
            alert.setRiskScore(Math.min(score, 100));
            alert.setReason(String.join("; ", reasons));
            alert.setAmount(tx.getAmount());
            fraudAlertRepository.save(alert);
            return new FraudAssessment(score >= 80, score, severity, alert.getReason());
        }

        return new FraudAssessment(false, score, "LOW", "Normal pattern");
    }

    public record FraudAssessment(boolean blockTransfer, int riskScore, String severity, String reason) {}
}
