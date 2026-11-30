package com.wallet.goldpay.auth;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/** Single timestamp format for auth responses, matching the rest of the demo. */
final class AuthTime {

    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00"));

    private AuthTime() {
    }

    static String format(Instant instant) {
        return FORMATTER.format(instant);
    }
}
