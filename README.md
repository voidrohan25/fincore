# FinCore — Distributed FinTech Banking & Transaction Processing System

Production-minded banking & ledger system built with **Java 21, Spring Boot, React, TypeScript, Kafka, PostgreSQL/H2, Prometheus**.

## Key Features
- **Double-Entry Ledger**: Every transfer writes immutable, balanced `DEBIT` & `CREDIT` rows.
- **Idempotency**: `Idempotency-Key` prevents duplicate charges on client retries.
- **Concurrency Control**: Deadlock-free UUID-ordered `PESSIMISTIC_WRITE` row locking.
- **Saga Pattern & Circuit Breaker**: Multi-step transfer state machine with compensating rollback and resilient downstream dispatch.
- **Fraud Detection**: Real-time velocity, high-amount, and account-drain anomaly scoring.
- **Reconciliation Engine**: Admin endpoint verifying ledger invariants across all accounts.
- **Observability**: Spring Actuator + Micrometer Prometheus metrics (`/actuator/prometheus`), OpenAPI (`/api/docs/openapi.json`), and immutable Audit Logs.

## Quick Start (Zero-Setup Local Mode)
1. **Backend** (runs on `http://localhost:8080` with H2 in-memory DB):
   ```powershell
   cd backend
   .\mvnw.cmd spring-boot:run
   ```
2. **Frontend** (runs on `http://localhost:5173`):
   ```powershell
   cd frontend
   npm install
   npm run dev
   ```
3. **Run Tests**:
   ```powershell
   cd backend
   .\mvnw.cmd test
   ```

## Demo Credentials
- **Alice (User)**: `alice@fincore.io` / `Alice@123`
- **Bob (User)**: `bob@fincore.io` / `Bob@123`
- **Admin**: `admin@fincore.io` / `Admin@123`
