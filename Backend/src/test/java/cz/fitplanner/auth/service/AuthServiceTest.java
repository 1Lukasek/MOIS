package cz.fitplanner.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cz.fitplanner.auth.dto.AuthDtos.AccountDeletion;
import cz.fitplanner.auth.dto.AuthDtos.LoginRequest;
import cz.fitplanner.auth.dto.AuthDtos.PasswordChange;
import cz.fitplanner.auth.entity.User;
import cz.fitplanner.auth.repository.UserRepository;
import cz.fitplanner.common.ApiException;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceTest {

    private static final String EMAIL = "jana@example.test";

    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final JwtService jwt = mock(JwtService.class);
    private final AuthService service = new AuthService(users, encoder, jwt, new LoginAttempts());
    private final AccountService accounts = new AccountService(users);
    private final User user = new User();

    @BeforeEach
    void anAccount() {
        user.setId(7L);
        user.setEmail(EMAIL);
        user.setFirstName("Jana");
        user.setLastName("Nová");
        user.setPasswordHash(encoder.encode("old-password"));
        when(users.findById(7L)).thenReturn(Optional.of(user));
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));
    }

    private static HttpStatus statusOf(Runnable action) {
        return (HttpStatus) assertThrows(ApiException.class, action::run).getStatus();
    }

    @Test
    void wrongPasswordsLockTheEmailEvenForTheRightOne() {
        for (int i = 0; i < LoginAttempts.MAX_ATTEMPTS; i++) {
            assertEquals(HttpStatus.UNAUTHORIZED, statusOf(() -> service.login(new LoginRequest(EMAIL, "guess"))));
        }

        assertEquals(HttpStatus.TOO_MANY_REQUESTS,
                statusOf(() -> service.login(new LoginRequest(" JANA@example.test ", "old-password"))));
    }

    @Test
    void changingThePasswordNeedsTheCurrentOneAndEndsEarlierTokens() {
        assertEquals(HttpStatus.BAD_REQUEST,
                statusOf(() -> service.changePassword(7L, new PasswordChange("guess", "new-password"))));
        assertTrue(encoder.matches("old-password", user.getPasswordHash()));
        assertTrue(accounts.acceptsToken(7L, 0));

        service.changePassword(7L, new PasswordChange("old-password", "new-password"));

        assertTrue(encoder.matches("new-password", user.getPasswordHash()));
        assertFalse(accounts.acceptsToken(7L, 0));
        assertTrue(accounts.acceptsToken(7L, 1));
        verify(jwt).issue(7L, 1);
    }

    @Test
    void deletingNeedsThePasswordAndRemovesWhoseAccountItWas() {
        assertEquals(HttpStatus.BAD_REQUEST, statusOf(() -> service.delete(7L, new AccountDeletion("guess"))));
        assertEquals(EMAIL, user.getEmail());

        service.delete(7L, new AccountDeletion("old-password"));

        assertEquals("deleted-7", user.getEmail());
        assertEquals("Smazaný účet", user.getFirstName() + " " + user.getLastName());
        assertEquals("", user.getPasswordHash());
        assertNotNull(user.getDeletedAt());
        assertFalse(accounts.acceptsToken(7L, 0));
        // Even if it were still found, a deleted account cannot sign in.
        assertEquals(HttpStatus.UNAUTHORIZED, statusOf(() -> service.login(new LoginRequest(EMAIL, "old-password"))));
    }
}
