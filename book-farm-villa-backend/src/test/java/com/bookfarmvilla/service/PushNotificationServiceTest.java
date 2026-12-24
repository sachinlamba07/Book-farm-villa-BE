package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.RegisterDeviceTokenRequest;
import com.bookfarmvilla.entity.DeviceToken;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.exception.UnauthorizedException;
import com.bookfarmvilla.repository.DeviceTokenRepository;
import com.bookfarmvilla.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PushNotificationServiceTest {

    @Mock
    private DeviceTokenRepository deviceTokenRepository;
    @Mock
    private UserRepository userRepository;

    private PushNotificationService service(String firebaseJson) {
        return new PushNotificationService(deviceTokenRepository, userRepository,
                RestClient.builder(), new ObjectMapper(),
                Clock.fixed(Instant.parse("2026-12-24T00:00:00Z"), ZoneOffset.UTC),
                firebaseJson);
    }

    @Test
    void registerTokenSavesTokenForLoggedInUser() {
        User user = new User();
        user.setId("user-1");
        when(userRepository.findById("user-1")).thenReturn(Optional.of(user));
        when(deviceTokenRepository.findByToken("fcm-token-1")).thenReturn(Optional.empty());

        service("").registerToken("user-1",
                new RegisterDeviceTokenRequest("fcm-token-1", null));

        ArgumentCaptor<DeviceToken> captor = ArgumentCaptor.forClass(DeviceToken.class);
        verify(deviceTokenRepository).save(captor.capture());
        assertEquals("user-1", captor.getValue().getUser().getId());
        assertEquals("fcm-token-1", captor.getValue().getToken());
        assertEquals("ANDROID", captor.getValue().getPlatform());
    }

    @Test
    void registerTokenMovesExistingTokenToNewUser() {
        User user = new User();
        user.setId("user-2");
        DeviceToken existing = new DeviceToken();
        existing.setToken("fcm-token-1");
        when(userRepository.findById("user-2")).thenReturn(Optional.of(user));
        when(deviceTokenRepository.findByToken("fcm-token-1"))
                .thenReturn(Optional.of(existing));

        service("").registerToken("user-2",
                new RegisterDeviceTokenRequest("fcm-token-1", "android"));

        verify(deviceTokenRepository).save(existing);
        assertEquals("user-2", existing.getUser().getId());
    }

    @Test
    void registerTokenRejectsUnknownUser() {
        when(userRepository.findById("missing")).thenReturn(Optional.empty());
        assertThrows(UnauthorizedException.class, () -> service("")
                .registerToken("missing", new RegisterDeviceTokenRequest("t", null)));
        verify(deviceTokenRepository, never()).save(any());
    }

    @Test
    void notifyUserWithoutFirebaseConfigIsSafeNoOp() {
        // No FIREBASE_SERVICE_ACCOUNT_JSON: must not throw and must not
        // even look up tokens, so booking flows are unaffected.
        service("").notifyUser("user-1", "Booking confirmed", "Body",
                Map.of("type", "BOOKING_CONFIRMED"));
        verify(deviceTokenRepository, never()).findByUser_Id(any());
    }
}
