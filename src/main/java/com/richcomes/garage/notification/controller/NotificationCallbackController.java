package com.richcomes.garage.notification.controller;

import com.richcomes.garage.notification.provider.CallbackSignatureVerifier;
import com.richcomes.garage.notification.service.NotificationCallbackService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/notifications/callback")
public class NotificationCallbackController {

    private final CallbackSignatureVerifier verifier;

    private final NotificationCallbackService service;

    @Value("${notification.callback.enabled:false}")
    private boolean enabled;

    @Value("${notification.callback.base-url:}")
    private String baseUrl;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public NotificationCallbackController(

            CallbackSignatureVerifier verifier,

            NotificationCallbackService service) {

        this.verifier = verifier;

        this.service = service;
    }

    // =====================================================
    // TWILIO DELIVERY CALLBACK
    // =====================================================

    @PostMapping(

            value = "/{id}",

            consumes =
                    MediaType.APPLICATION_FORM_URLENCODED_VALUE
    )
    public ResponseEntity<Void> callback(

            @PathVariable Long id,

            @RequestHeader(
                    value = "X-Twilio-Signature",
                    required = false
            )
            String signature,

            @RequestParam
            MultiValueMap<String, String> parameters) {

        // =================================================
        // CHECK CALLBACK CONFIGURATION
        // =================================================

        if (!enabled

                || baseUrl == null

                || baseUrl.isBlank()) {

            return ResponseEntity.notFound().build();
        }

        // =================================================
        // VALIDATE NOTIFICATION ID
        // =================================================

        if (id == null || id <= 0) {

            return ResponseEntity.badRequest().build();
        }

        // =================================================
        // VALIDATE SIGNATURE HEADER
        // =================================================

        if (signature == null || signature.isBlank()) {

            return ResponseEntity.status(403).build();
        }

        // =================================================
        // VALIDATE CALLBACK PARAMETERS
        // =================================================

        if (parameters == null || parameters.isEmpty()) {

            return ResponseEntity.badRequest().build();
        }

        // Reject ambiguous or malformed parameters.

        if (parameters.entrySet().stream()
                .anyMatch(entry ->

                        entry.getKey() == null

                        || entry.getKey().isBlank()

                        || entry.getValue() == null

                        || entry.getValue().size() != 1

                        || entry.getValue().get(0) == null

                )) {

            return ResponseEntity.badRequest().build();
        }

        // =================================================
        // BUILD CALLBACK URL
        // =================================================

        String base = baseUrl.trim()
                .replaceAll("/+$", "");

        try {

            URI uri = URI.create(base);

            if (!"https".equalsIgnoreCase(uri.getScheme())

                    || uri.getHost() == null

                    || uri.getUserInfo() != null

                    || uri.getQuery() != null

                    || uri.getFragment() != null) {

                return ResponseEntity.status(503).build();
            }

        } catch (IllegalArgumentException e) {

            return ResponseEntity.status(503).build();
        }

        String callbackUrl =

                base

                + "/api/v1/notifications/callback/"

                + id;

        // =================================================
        // VERIFY TWILIO SIGNATURE
        // =================================================

        boolean validSignature = verifier.verify(

                callbackUrl,

                parameters.toSingleValueMap(),

                signature
        );

        if (!validSignature) {

            return ResponseEntity.status(403).build();
        }

        // =================================================
        // EXTRACT AUTHENTICATED CALLBACK DATA
        // =================================================

        String messageSid =
                parameters.getFirst("MessageSid");

        String messageStatus =
                parameters.getFirst("MessageStatus");

        String errorCode =
                parameters.getFirst("ErrorCode");

        // =================================================
        // VALIDATE CALLBACK DATA
        // =================================================

        if (messageSid == null

                || messageSid.isBlank()

                || messageStatus == null

                || messageStatus.isBlank()

                || messageStatus.length() > 30) {

            return ResponseEntity.badRequest().build();
        }

        if (errorCode != null
                && errorCode.length() > 100) {

            return ResponseEntity.badRequest().build();
        }

        // =================================================
        // UPDATE PROVIDER DELIVERY STATUS
        // =================================================

        service.updateDeliveryStatus(

                id,

                messageSid,

                messageStatus,

                errorCode
        );

        // Successfully processed callback.

        return ResponseEntity.noContent().build();
    }
}
