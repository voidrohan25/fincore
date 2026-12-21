package com.fincore.controller;

import com.fincore.domain.Notification;
import com.fincore.repository.NotificationRepository;
import com.fincore.security.JwtService.JwtClaims;
import com.fincore.service.NotificationService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationRepository notificationRepository;
    private final NotificationService notificationService;

    public NotificationController(NotificationRepository notificationRepository, NotificationService notificationService) {
        this.notificationRepository = notificationRepository;
        this.notificationService = notificationService;
    }

    @GetMapping
    public List<Notification> myNotifications(@AuthenticationPrincipal JwtClaims claims) {
        return notificationRepository.findByUserIdOrderByCreatedAtDesc(claims.userId());
    }

    @GetMapping("/stream")
    public SseEmitter stream(@AuthenticationPrincipal JwtClaims claims) {
        return notificationService.subscribe(claims.userId());
    }
}
