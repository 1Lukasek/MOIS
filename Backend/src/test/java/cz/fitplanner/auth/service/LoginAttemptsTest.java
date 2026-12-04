package cz.fitplanner.auth.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import cz.fitplanner.common.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class LoginAttemptsTest {

    private Instant now = Instant.parse("2026-12-04T12:00:00Z");
    private final LoginAttempts attempts = new LoginAttempts(new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    });

    private void use(String email, int times) {
        for (int i = 0; i < times; i++) {
            attempts.attempt(email);
        }
    }

    @Test
    void theSixthAttemptIsRefusedAndRefusalsDoNotProlongTheLock() {
        use("a@example.test", LoginAttempts.MAX_ATTEMPTS);

        ApiException refused = assertThrows(ApiException.class, () -> attempts.attempt("a@example.test"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, refused.getStatus());
        assertEquals("Příliš mnoho neúspěšných pokusů. Zkuste to znovu za 15 min.", refused.getMessage());
        assertDoesNotThrow(() -> attempts.attempt("b@example.test"));

        now = now.plus(Duration.ofMinutes(10));
        assertThrows(ApiException.class, () -> attempts.attempt("a@example.test"));

        now = now.plus(Duration.ofMinutes(5));
        assertDoesNotThrow(() -> use("a@example.test", LoginAttempts.MAX_ATTEMPTS));
    }

    @Test
    void theRightPasswordStartsTheCountAgain() {
        use("a@example.test", LoginAttempts.MAX_ATTEMPTS);
        attempts.succeeded("a@example.test");

        assertDoesNotThrow(() -> use("a@example.test", LoginAttempts.MAX_ATTEMPTS));
    }
}
