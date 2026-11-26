package com.richcomes.garage.notification.provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;
import java.util.HashMap;
import java.util.LinkedHashMap;

import static org.junit.jupiter.api.Assertions.*;

class TwilioCallbackSignatureVerifierTest {

    private static final String TOKEN =
            "fake-unit-test-token";

    private static final String URL =
            "https://example.com/api/v1/notifications/callback/1";

    private static final String MESSAGE_SID =
            "SM0123456789abcdef0123456789abcdef";

    private TwilioCallbackSignatureVerifier verifier;

    private Map<String, String> parameters;

    // =====================================================
    // TEST SETUP
    // =====================================================

    @BeforeEach
    void setUp() {

        verifier =
                new TwilioCallbackSignatureVerifier();

        ReflectionTestUtils.setField(
                verifier,
                "authToken",
                TOKEN
        );

        parameters = Map.of(
                "MessageSid", MESSAGE_SID,
                "MessageStatus", "delivered"
        );
    }

    // =====================================================
    // VALID SIGNATURE TESTS
    // =====================================================

    @Test
    void validSignatureShouldBeAccepted()
            throws Exception {

        String signature = sign(URL, parameters);

        assertTrue(verifier.verify(
                URL,
                parameters,
                signature
        ));
    }

    @Test
    void parameterOrderShouldNotAffectSignature()
            throws Exception {

        String signature = sign(URL, parameters);

        Map<String, String> reordered =
                new LinkedHashMap<>();

        reordered.put(
                "MessageStatus",
                "delivered"
        );

        reordered.put(
                "MessageSid",
                MESSAGE_SID
        );

        assertTrue(verifier.verify(
                URL,
                reordered,
                signature
        ));
    }

    @Test
    void signedErrorCodeShouldBeAccepted()
            throws Exception {

        Map<String, String> failedParameters =
                Map.of(
                        "MessageSid", MESSAGE_SID,
                        "MessageStatus", "failed",
                        "ErrorCode", "30003"
                );

        String signature =
                sign(URL, failedParameters);

        assertTrue(verifier.verify(
                URL,
                failedParameters,
                signature
        ));
    }

    @Test
    void emptyParameterValueShouldBeAcceptedWhenSigned()
            throws Exception {

        Map<String, String> callbackParameters =
                Map.of(
                        "MessageSid", MESSAGE_SID,
                        "MessageStatus", "delivered",
                        "ErrorCode", ""
                );

        assertTrue(verifier.verify(
                URL,
                callbackParameters,
                sign(URL, callbackParameters)
        ));
    }

    // =====================================================
    // INVALID SIGNATURE TESTS
    // =====================================================

    @Test
    void invalidSignatureShouldBeRejected() {

        assertFalse(verifier.verify(
                URL,
                parameters,
                "invalid-signature"
        ));
    }

    @Test
    void missingSignatureShouldBeRejected() {

        assertFalse(verifier.verify(
                URL,
                parameters,
                null
        ));
    }

    @Test
    void blankSignatureShouldBeRejected() {

        assertFalse(verifier.verify(
                URL,
                parameters,
                ""
        ));
    }

    @Test
    void whitespaceSignatureShouldBeRejected() {

        assertFalse(verifier.verify(
                URL,
                parameters,
                "   "
        ));
    }

    @Test
    void incorrectSignatureLengthShouldBeRejected() {

        String signature =
                Base64.getEncoder()
                        .encodeToString(new byte[10]);

        assertFalse(verifier.verify(
                URL,
                parameters,
                signature
        ));
    }

    @Test
    void incorrectHmacShouldBeRejected()
            throws Exception {

        byte[] signature =
                Base64.getDecoder().decode(
                        sign(URL, parameters)
                );

        // Modify one byte of an otherwise valid HMAC.

        signature[0] ^= 1;

        String modifiedSignature =
                Base64.getEncoder()
                        .encodeToString(signature);

        assertFalse(verifier.verify(
                URL,
                parameters,
                modifiedSignature
        ));
    }

    // =====================================================
    // AUTH TOKEN VALIDATION
    // =====================================================

    @Test
    void missingAuthTokenShouldRejectCallback()
            throws Exception {

        String signature = sign(URL, parameters);

        ReflectionTestUtils.setField(
                verifier,
                "authToken",
                ""
        );

        assertFalse(verifier.verify(
                URL,
                parameters,
                signature
        ));
    }

    @Test
    void nullAuthTokenShouldRejectCallback()
            throws Exception {

        String signature = sign(URL, parameters);

        ReflectionTestUtils.setField(
                verifier,
                "authToken",
                null
        );

        assertFalse(verifier.verify(
                URL,
                parameters,
                signature
        ));
    }

    @Test
    void incorrectAuthTokenShouldRejectCallback()
            throws Exception {

        String signature = sign(URL, parameters);

        ReflectionTestUtils.setField(
                verifier,
                "authToken",
                "different-fake-token"
        );

        assertFalse(verifier.verify(
                URL,
                parameters,
                signature
        ));
    }

    // =====================================================
    // PARAMETER TAMPERING TESTS
    // =====================================================

    @Test
    void modifiedParametersShouldInvalidateSignature()
            throws Exception {

        String signature = sign(URL, parameters);

        Map<String, String> modified =
                Map.of(
                        "MessageSid", MESSAGE_SID,
                        "MessageStatus", "failed"
                );

        assertFalse(verifier.verify(
                URL,
                modified,
                signature
        ));
    }

    @Test
    void modifiedMessageSidShouldInvalidateSignature()
            throws Exception {

        String signature = sign(URL, parameters);

        Map<String, String> modified =
                new HashMap<>(parameters);

        modified.put(
                "MessageSid",
                "SM" + "1".repeat(32)
        );

        assertFalse(verifier.verify(
                URL,
                modified,
                signature
        ));
    }

    @Test
    void addedParameterShouldInvalidateSignature()
            throws Exception {

        String signature = sign(URL, parameters);

        Map<String, String> modified =
                new HashMap<>(parameters);

        modified.put(
                "ErrorCode",
                "30003"
        );

        assertFalse(verifier.verify(
                URL,
                modified,
                signature
        ));
    }

    @Test
    void removedParameterShouldInvalidateSignature()
            throws Exception {

        String signature = sign(URL, parameters);

        Map<String, String> modified =
                new HashMap<>(parameters);

        modified.remove("MessageStatus");

        assertFalse(verifier.verify(
                URL,
                modified,
                signature
        ));
    }

    @Test
    void modifiedErrorCodeShouldInvalidateSignature()
            throws Exception {

        Map<String, String> original =
                new HashMap<>(parameters);

        original.put("ErrorCode", "30003");

        String signature = sign(URL, original);

        Map<String, String> modified =
                new HashMap<>(original);

        modified.put("ErrorCode", "30007");

        assertFalse(verifier.verify(
                URL,
                modified,
                signature
        ));
    }

    // =====================================================
    // MALFORMED PARAMETER TESTS
    // =====================================================

    @Test
    void nullParametersShouldBeRejected()
            throws Exception {

        assertFalse(verifier.verify(
                URL,
                null,
                sign(URL, parameters)
        ));
    }

    @Test
    void nullParameterKeyShouldBeRejected()
            throws Exception {

        Map<String, String> modified =
                new HashMap<>(parameters);

        modified.put(null, "invalid");

        assertFalse(verifier.verify(
                URL,
                modified,
                sign(URL, parameters)
        ));
    }

    @Test
    void blankParameterKeyShouldBeRejected()
            throws Exception {

        Map<String, String> modified =
                new HashMap<>(parameters);

        modified.put(" ", "invalid");

        assertFalse(verifier.verify(
                URL,
                modified,
                sign(URL, modified)
        ));
    }

    @Test
    void nullParameterValueShouldBeRejected()
            throws Exception {

        Map<String, String> modified =
                new HashMap<>(parameters);

        modified.put("ErrorCode", null);

        assertFalse(verifier.verify(
                URL,
                modified,
                sign(URL, parameters)
        ));
    }

    // =====================================================
    // CALLBACK URL VALIDATION
    // =====================================================

    @Test
    void modifiedUrlShouldInvalidateSignature()
            throws Exception {

        String signature = sign(URL, parameters);

        assertFalse(verifier.verify(
                URL + "/modified",
                parameters,
                signature
        ));
    }

    @Test
    void differentNotificationIdShouldInvalidateSignature()
            throws Exception {

        String signature = sign(URL, parameters);

        String modifiedUrl =
                "https://example.com/api/v1/notifications/callback/2";

        assertFalse(verifier.verify(
                modifiedUrl,
                parameters,
                signature
        ));
    }

    @Test
    void nullUrlShouldBeRejected()
            throws Exception {

        assertFalse(verifier.verify(
                null,
                parameters,
                sign(URL, parameters)
        ));
    }

    @Test
    void blankUrlShouldBeRejected()
            throws Exception {

        assertFalse(verifier.verify(
                " ",
                parameters,
                sign(URL, parameters)
        ));
    }

    @Test
    void nonHttpsUrlShouldBeRejected()
            throws Exception {

        assertInvalidUrl(
                "http://example.com/callback"
        );
    }

    @Test
    void urlWithQueryShouldBeRejected()
            throws Exception {

        assertInvalidUrl(
                URL + "?token=test"
        );
    }

    @Test
    void urlWithFragmentShouldBeRejected()
            throws Exception {

        assertInvalidUrl(
                URL + "#section"
        );
    }

    @Test
    void urlWithUserInfoShouldBeRejected()
            throws Exception {

        assertInvalidUrl(
                "https://user@example.com/callback"
        );
    }

    @Test
    void urlWithoutHostShouldBeRejected()
            throws Exception {

        assertInvalidUrl(
                "https:///callback"
        );
    }

    @Test
    void malformedUrlShouldBeRejected()
            throws Exception {

        assertInvalidUrl(
                "not-a-valid-url"
        );
    }

    // =====================================================
    // TEST HELPERS
    // =====================================================

    private void assertInvalidUrl(
            String invalidUrl)
            throws Exception {

        // Even a correctly generated signature must not
        // bypass the configured callback URL policy.

        String signature =
                sign(invalidUrl, parameters);

        assertFalse(verifier.verify(
                invalidUrl,
                parameters,
                signature
        ));
    }

    private String sign(
            String url,
            Map<String, String> params)
            throws Exception {

        StringBuilder payload =
                new StringBuilder(url);

        new TreeMap<>(params)
                .forEach((key, value) ->
                        payload.append(key)
                               .append(value)
                );

        Mac mac =
                Mac.getInstance("HmacSHA1");

        mac.init(
                new SecretKeySpec(
                        TOKEN.getBytes(
                                StandardCharsets.UTF_8
                        ),
                        "HmacSHA1"
                )
        );

        return Base64.getEncoder()
                .encodeToString(
                        mac.doFinal(
                                payload.toString()
                                        .getBytes(
                                            StandardCharsets.UTF_8
                                        )
                        )
                );
    }
}
