package com.bookfarmvilla.controller;

import com.bookfarmvilla.dto.request.RegisterDeviceTokenRequest;
import com.bookfarmvilla.service.PushNotificationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Mobile push notification device registration. The app sends its FCM
 * token after login; the JWT principal is the user id, so a token is
 * always attached to the logged-in user only.
 */
@RestController
@RequestMapping("/api/mobile/notifications")
@PreAuthorize("isAuthenticated()")
public class MobileNotificationController {

    private final PushNotificationService pushNotificationService;

    public MobileNotificationController(PushNotificationService pushNotificationService) {
        this.pushNotificationService = pushNotificationService;
    }

    @PostMapping("/token")
    public ResponseEntity<Map<String, Boolean>> registerToken(
            Authentication authentication,
            @Valid @RequestBody RegisterDeviceTokenRequest request) {
        pushNotificationService.registerToken(authentication.getName(), request);
        return ResponseEntity.ok(Map.of("registered", true));
    }
}
