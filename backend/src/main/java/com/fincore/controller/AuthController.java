package com.fincore.controller;

import com.fincore.domain.BankAccount;
import com.fincore.domain.User;
import com.fincore.dto.Dtos.*;
import com.fincore.repository.BankAccountRepository;
import com.fincore.repository.UserRepository;
import com.fincore.security.JwtService;
import com.fincore.service.AuditService;
import com.fincore.service.DataSeeder;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserRepository userRepository;
    private final BankAccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;
    private final DataSeeder dataSeeder;

    public AuthController(
            UserRepository userRepository,
            BankAccountRepository accountRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuditService auditService,
            DataSeeder dataSeeder) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
        this.dataSeeder = dataSeeder;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest req) {
        if (userRepository.existsByEmail(req.email())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }
        User u = new User();
        u.setEmail(req.email().toLowerCase());
        u.setFullName(req.fullName());
        u.setPasswordHash(passwordEncoder.encode(req.password()));
        u.setRole("ROLE_USER");
        u = userRepository.save(u);

        // Create default checking account with $5,000 welcome balance funded from Treasury
        BankAccount acc = new BankAccount();
        acc.setOwner(u);
        acc.setAccountNumber("FC-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        acc.setAccountType("CHECKING");
        acc.setBalance(BigDecimal.ZERO);
        acc = accountRepository.save(acc);

        BankAccount treasury = accountRepository.findByAccountNumber("FC-TREASURY-0001").orElse(null);
        if (treasury != null) {
            dataSeeder.fundFromTreasury(treasury, acc, new BigDecimal("5000.0000"), "Welcome Deposit");
        }

        auditService.record(u.getEmail(), "USER_REGISTERED", "USER", u.getId().toString(), "Registered new user");
        String token = jwtService.generateToken(u.getId(), u.getEmail(), u.getRole());
        return new AuthResponse(token, u.getId(), u.getEmail(), u.getFullName(), u.getRole());
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest req) {
        User u = userRepository.findByEmail(req.email().toLowerCase())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials"));
        if (!passwordEncoder.matches(req.password(), u.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }
        String token = jwtService.generateToken(u.getId(), u.getEmail(), u.getRole());
        return new AuthResponse(token, u.getId(), u.getEmail(), u.getFullName(), u.getRole());
    }
}
