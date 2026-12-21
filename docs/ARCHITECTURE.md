# FinCore Architecture & Engineering Decisions

## System Architecture
```
React + TypeScript Client
   │  (JWT HS256 + Idempotency-Key)
   ▼
Spring Boot Modular Monolith (Java 21)
   ├── Auth & RBAC (BCrypt + JWT)
   ├── Account & Beneficiary Service
   ├── Transfer Saga Orchestrator
   │     ├── Idempotency Guard (idempotency_records)
   │     ├── Deadlock-Free Pessimistic Locking (UUID-ordered FOR UPDATE)
   │     ├── Fraud & Velocity Scoring Engine
   │     ├── Double-Entry Ledger (Balanced DEBIT / CREDIT)
   │     └── Compensating Rollback on Downstream Failure
   ├── Circuit Breaker (CLOSED / OPEN / HALF_OPEN)
   ├── Event Publisher (Apache Kafka / Local Event Bus)
   └── Reconciliation Engine (SUM(CREDIT) - SUM(DEBIT) == Balance)
```

## Key Invariants
1. **Zero-Sum Double-Entry Ledger**: Every movement of funds produces a `DEBIT` and `CREDIT` pair with the same `journalId`.
2. **Deadlock-Free Concurrency**: Locks on `bank_accounts` are always acquired in ascending UUID order.
3. **Idempotent Retries**: Repeating a request with the same `Idempotency-Key` returns the original `BankTransaction` without re-debiting.
