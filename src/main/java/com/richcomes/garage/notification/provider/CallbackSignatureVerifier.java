package com.richcomes.garage.notification.provider;

import java.util.Map;

public interface CallbackSignatureVerifier {

    boolean verify(
            String callbackUrl,
            Map<String, String> parameters,
            String signature
    );
}