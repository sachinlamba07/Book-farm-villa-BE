package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.RegisterDeviceTokenRequest;
import com.bookfarmvilla.entity.DeviceToken;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.exception.UnauthorizedException;
import com.bookfarmvilla.repository.DeviceTokenRepository;
import com.bookfarmvilla.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Mobile push notifications through Firebase Cloud Messaging (FCM HTTP v1).
 *
 * The Firebase service-account JSON comes only from the server environment
 * variable FIREBASE_SERVICE_ACCOUNT_JSON (see application.yml); it is never
 * committed and never logged. When it is not set, sending is a safe no-op
 * (one warning log), so booking/ticket/payout flows keep working exactly
 * as before. No new dependency: the OAuth2 access token is obtained by
 * signing a short-lived RS256 JWT with the service-account private key
 * using only the JDK, then calling the FCM v1 send endpoint.
 *
 * Notification text is plain US English (app rule). The Android channel id
 * matches the app's BookFarmVillaMessagingService channel.
 */
@Service
public class PushNotificationService {

    private static final Logger log = LoggerFactory.getLogger(PushNotificationService.class);
    static final String ANDROID_CHANNEL_ID = "bookfarmvilla_alerts_v2";
    private static final String FCM_SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";

    private final DeviceTokenRepository deviceTokenRepository;
    private final UserRepository userRepository;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final String serviceAccountJson;

    // Cached OAuth2 access token (valid about an hour).
    private volatile String cachedAccessToken;
    private volatile Instant cachedAccessTokenExpiry = Instant.EPOCH;

    public PushNotificationService(
            DeviceTokenRepository deviceTokenRepository,
            UserRepository userRepository,
            RestClient.Builder restClientBuilder,
            ObjectMapper objectMapper,
            Clock clock,
            @Value("${app.notifications.firebase-service-account-json:}") String serviceAccountJson) {
        this.deviceTokenRepository = deviceTokenRepository;
        this.userRepository = userRepository;
        this.restClient = restClientBuilder.build();
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.serviceAccountJson = serviceAccountJson;
    }

    /** Registers (or moves) this device token to the logged-in user. */
    @Transactional
    public void registerToken(String userId, RegisterDeviceTokenRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));
        String token = request.token().trim();
        DeviceToken deviceToken = deviceTokenRepository.findByToken(token)
                .orElseGet(DeviceToken::new);
        deviceToken.setUser(user);
        deviceToken.setToken(token);
        deviceToken.setPlatform(request.platform() == null || request.platform().isBlank()
                ? "ANDROID" : request.platform().trim().toUpperCase());
        deviceTokenRepository.save(deviceToken);
    }

    /**
     * Sends a push to every device of one user. Fire-and-forget: failures
     * are logged, never thrown into the booking/ticket/payout flow.
     * Data values must be strings (FCM rule); nulls are dropped.
     */
    @Async("notificationExecutor")
    @Transactional
    public void notifyUser(String userId, String title, String body, Map<String, String> data) {
        if (userId == null || userId.isBlank()) {
            return;
        }
        if (serviceAccountJson == null || serviceAccountJson.isBlank()) {
            log.warn("Firebase is not configured (FIREBASE_SERVICE_ACCOUNT_JSON); "
                    + "push '{}' was not sent", title);
            return;
        }
        List<DeviceToken> tokens = deviceTokenRepository.findByUser_Id(userId);
        if (tokens.isEmpty()) {
            log.info("No device token for user; push '{}' skipped", title);
            return;
        }
        String accessToken;
        String projectId;
        try {
            JsonNode account = objectMapper.readTree(serviceAccountJson);
            projectId = account.path("project_id").asText("");
            accessToken = accessToken(account);
        } catch (Exception exception) {
            log.error("Could not read Firebase service account config ({})",
                    exception.getClass().getSimpleName());
            return;
        }
        for (DeviceToken deviceToken : tokens) {
            sendToToken(projectId, accessToken, deviceToken, title, body, data);
        }
    }

    private void sendToToken(String projectId, String accessToken, DeviceToken deviceToken,
                             String title, String body, Map<String, String> data) {
        Map<String, String> cleanData = new LinkedHashMap<>();
        if (data != null) {
            data.forEach((key, value) -> {
                if (key != null && value != null) {
                    cleanData.put(key, value);
                }
            });
        }
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("token", deviceToken.getToken());
        message.put("notification", Map.of("title", title, "body", body));
        if (!cleanData.isEmpty()) {
            message.put("data", cleanData);
        }
        message.put("android", Map.of(
                "priority", "HIGH",
                "notification", Map.of("channel_id", ANDROID_CHANNEL_ID)));
        try {
            restClient.post()
                    .uri("https://fcm.googleapis.com/v1/projects/" + projectId + "/messages:send")
                    .header("Authorization", "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("message", message))
                    .retrieve()
                    .toBodilessEntity();
            log.info("Push '{}' sent", title);
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            String responseBody = exception.getResponseBodyAsString();
            if (status == 404 || responseBody.contains("UNREGISTERED")
                    || responseBody.contains("INVALID_ARGUMENT")) {
                // Dead token (app uninstalled / token rotated): stop sending to it.
                deviceTokenRepository.deleteByToken(deviceToken.getToken());
                log.info("Removed dead device token after FCM HTTP {}", status);
            } else {
                log.error("FCM rejected push '{}' (HTTP {})", title, status);
            }
        } catch (RestClientException exception) {
            log.error("Could not send push '{}' through FCM ({})",
                    title, exception.getClass().getSimpleName());
        }
    }

    /** OAuth2 access token from the service account, cached until near expiry. */
    private synchronized String accessToken(JsonNode account) throws Exception {
        Instant now = Instant.now(clock);
        if (cachedAccessToken != null && now.isBefore(cachedAccessTokenExpiry.minusSeconds(60))) {
            return cachedAccessToken;
        }
        String clientEmail = account.path("client_email").asText("");
        String privateKeyPem = account.path("private_key").asText("");
        long issuedAt = now.getEpochSecond();
        String header = base64Url("{\"alg\":\"RS256\",\"typ\":\"JWT\"}");
        String claims = base64Url(objectMapper.writeValueAsString(Map.of(
                "iss", clientEmail,
                "scope", FCM_SCOPE,
                "aud", TOKEN_URL,
                "iat", issuedAt,
                "exp", issuedAt + 3600)));
        String unsigned = header + "." + claims;
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(privateKey(privateKeyPem));
        signature.update(unsigned.getBytes(StandardCharsets.UTF_8));
        String jwt = unsigned + "." + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(signature.sign());

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer");
        form.add("assertion", jwt);
        String response = restClient.post()
                .uri(TOKEN_URL)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(String.class);
        JsonNode tokenNode = objectMapper.readTree(response);
        cachedAccessToken = tokenNode.path("access_token").asText("");
        long expiresIn = tokenNode.path("expires_in").asLong(3600);
        cachedAccessTokenExpiry = now.plusSeconds(expiresIn);
        return cachedAccessToken;
    }

    private PrivateKey privateKey(String pem) throws Exception {
        String base64 = pem.replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
        byte[] der = Base64.getDecoder().decode(base64);
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    private String base64Url(String text) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}
