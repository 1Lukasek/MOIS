package cz.fitplanner.auth.service;

import cz.fitplanner.common.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Stops password guessing: after MAX_ATTEMPTS wrong passwords in a row an e-mail is refused for LOCK. Counted per
 * e-mail whether or not an account has it. Kept in memory, a restart forgets it.
 */
@Component
public class LoginAttempts {

    static final int MAX_ATTEMPTS = 5;
    static final Duration LOCK = Duration.ofMinutes(15);

    private record Attempts(int count, Instant last) {
    }

    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();
    private final Clock clock;

    public LoginAttempts() {
        this(Clock.systemUTC());
    }

    LoginAttempts(Clock clock) {
        this.clock = clock;
    }

    /**
     * Counts an attempt before the password is checked, so that parallel guesses cannot slip past the limit.
     * Throws 429 once the e-mail is over it.
     */
    void attempt(String email) {
        Instant now = clock.instant();
        attempts.values().removeIf(old -> !now.isBefore(old.last().plus(LOCK)));
        Attempts counted = attempts.merge(email, new Attempts(1, now),
                // A refused attempt does not make the lock last longer.
                (old, first) -> new Attempts(old.count() + 1, old.count() < MAX_ATTEMPTS ? now : old.last()));
        if (counted.count() > MAX_ATTEMPTS) {
            long minutes = Duration.between(now, counted.last().plus(LOCK)).plusSeconds(59).toMinutes();
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Příliš mnoho neúspěšných pokusů. Zkuste to znovu za " + minutes + " min.");
        }
    }

    /** The password was right: the count starts again. */
    void succeeded(String email) {
        attempts.remove(email);
    }
}
