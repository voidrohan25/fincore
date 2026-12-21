package com.fincore.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "idempotency_records")
public class IdempotencyRecord {
    @Id
    @Column(name = "idempotency_key", nullable = false, unique = true)
    private String key;

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID transactionId;

    @Column(nullable = false, length = 4000)
    private String responsePayload;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    public String getKey() { return key; }
    public void setKey(String key) { this.key = key; }
    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public UUID getTransactionId() { return transactionId; }
    public void setTransactionId(UUID transactionId) { this.transactionId = transactionId; }
    public String getResponsePayload() { return responsePayload; }
    public void setResponsePayload(String responsePayload) { this.responsePayload = responsePayload; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
