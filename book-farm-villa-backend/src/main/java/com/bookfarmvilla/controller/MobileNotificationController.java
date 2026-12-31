package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.RegisterDeviceTokenRequest;
import com.bookfarmvilla.dto.response.NotificationsListResponse;
import com.bookfarmvilla.service.InAppNotificationService;
import com.bookfarmvilla.service.PushNotificationService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Mobile notifications: FCM device token registration plus per-user in-app
 * bell notifications. The JWT principal is the user id, so every read/write
 * is strictly scoped to the logged-in user only.
 */
@RestController
@RequestMapping("/api/mobile/notifications")
@PreAuthorize("isAuthenticated()")
public class MobileNotificationController {

    private final PushNotificationService pushNotificationService;
    private InAppNotificationService inAppNotificationService;

    public MobileNotificationController(PushNotificationService pushNotificationService) {
        this.pushNotificationService = pushNotificationService;
    }

    @Autowired(required = false)
    void setInAppNotificationService(InAppNotificationService inAppNotificationService) {
        this.inAppNotificationService = inAppNotificationService;
    }

    @PostMapping("/token")
    public ResponseEntity<Map<String, Boolean>> registerToken(
            Authentication authentication,
            @Valid @RequestBody RegisterDeviceTokenRequest request) {
        pushNotificationService.registerToken(authentication.getName(), request);
        return ResponseEntity.ok(Map.of("registered", true));
    }

    @GetMapping
    public ResponseEntity<NotificationsListResponse> list(Authentication authentication) {
        return ResponseEntity.ok(inAppNotificationService.listForUser(authentication.getName()));
    }

    @PostMapping("/{id}/read")
    public ResponseEntity<Map<String, Object>> markRead(
            Authentication authentication,
            @PathVariable String id,
            @RequestBody(required = false) Map<String, Object> ignoredBody) {
        return ResponseEntity.ok(inAppNotificationService.markRead(authentication.getName(), id));
    }

    @PostMapping("/read-all")
    public ResponseEntity<Map<String, Object>> markAllRead(
            Authentication authentication,
            @RequestBody(required = false) Map<String, Object> ignoredBody) {
        return ResponseEntity.ok(inAppNotificationService.markAllRead(authentication.getName()));
    }
}
