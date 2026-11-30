package com.richcomes.garage.notification.provider;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;

@Component
public class TwilioCallbackSignatureVerifier
        implements CallbackSignatureVerifier {

    private static final String HMAC_ALGORITHM =
            "HmacSHA1";

    private static final int HMAC_LENGTH = 20;

    @Value("${notification.sms.twilio.auth-token:}")
    private String authToken;

    // =====================================================
    // VERIFY CALLBACK SIGNATURE
    // =====================================================

    @Override
    public boolean verify(

            String callbackUrl,

            Map<String, String> parameters,

            String signature) {

        // Validate configuration and required inputs.

        if (authToken == null

                || authToken.isBlank()

                || callbackUrl == null

                || callbackUrl.isBlank()

                || parameters == null

                || signature == null

                || signature.isBlank()) {

            return false;
        }

        try {

            // Validate callback URL.

            URI uri = URI.create(callbackUrl);

            if (!"https".equalsIgnoreCase(uri.getScheme())

                    || uri.getHost() == null

                    || uri.getUserInfo() != null

                    || uri.getQuery() != null

                    || uri.getFragment() != null) {

                return false;
            }

            // Validate callback parameters.

            for (Map.Entry<String, String> entry
                    : parameters.entrySet()) {

                if (entry.getKey() == null

                        || entry.getKey().isBlank()

                        || entry.getValue() == null) {

                    return false;
                }
            }

            // Decode the provider signature.

            byte[] received =
                    Base64.getDecoder().decode(signature);

            if (received.length != HMAC_LENGTH) {

                return false;
            }

            // Build the expected signing payload.

            StringBuilder payload =
                    new StringBuilder(callbackUrl);

            // Sort parameters alphabetically.

            new TreeMap<>(parameters)
                    .forEach((key, value) ->
                            payload.append(key)
                                   .append(value)
                    );

            // Initialize HMAC using the protected token.

            Mac mac =
                    Mac.getInstance(HMAC_ALGORITHM);

            mac.init(
                    new SecretKeySpec(
                            authToken.getBytes(
                                    StandardCharsets.UTF_8
                            ),
                            HMAC_ALGORITHM
                    )
            );

            // Generate the expected signature.

            byte[] expected = mac.doFinal(

                    payload.toString()
                            .getBytes(
                                    StandardCharsets.UTF_8
                            )
            );

            // Constant-time signature comparison.

            return MessageDigest.isEqual(
                    expected,
                    received
            );

        } catch (Exception e) {

            // Reject malformed requests.
            // Never expose tokens or signature details.

            return false;
        }
    }
}
