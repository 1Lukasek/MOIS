package cz.fitplanner.auth.service;

import cz.fitplanner.auth.dto.AuthDtos.AccountDeletion;
import cz.fitplanner.auth.dto.AuthDtos.LoginRequest;
import cz.fitplanner.auth.dto.AuthDtos.PasswordChange;
import cz.fitplanner.auth.dto.AuthDtos.RegisterRequest;
import cz.fitplanner.auth.dto.AuthDtos.TokenResponse;
import cz.fitplanner.auth.entity.User;
import cz.fitplanner.auth.repository.UserRepository;
import cz.fitplanner.common.ApiException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginAttempts attempts;

    @Transactional
    public TokenResponse register(RegisterRequest request) {
        if (tooLong(request.password())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Heslo je příliš dlouhé.");
        }
        String email = AccountService.normalizeEmail(request.email());
        if (users.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "Účet s tímto e-mailem už existuje.");
        }
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFirstName(request.firstName().trim());
        user.setLastName(request.lastName().trim());
        users.save(user);
        return jwtService.issue(user.getId(), user.getTokenVersion());
    }

    @Transactional(readOnly = true)
    public TokenResponse login(LoginRequest request) {
        String email = AccountService.normalizeEmail(request.email());
        attempts.attempt(email);
        User user = users.findByEmail(email)
                .filter(u -> u.getDeletedAt() == null && matches(request.password(), u))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Neplatný e-mail nebo heslo."));
        attempts.succeeded(email);
        return jwtService.issue(user.getId(), user.getTokenVersion());
    }

    /** Tokens issued before stop working; the returned one keeps this device signed in. */
    @Transactional
    public TokenResponse changePassword(long userId, PasswordChange request) {
        User user = confirmed(userId, request.currentPassword());
        if (tooLong(request.newPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Heslo je příliš dlouhé.");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setTokenVersion(user.getTokenVersion() + 1);
        return jwtService.issue(user.getId(), user.getTokenVersion());
    }

    /**
     * Removes whose account it was: it cannot sign in any more and the e-mail is free to register again. Profile,
     * training and meal data stay under the account's id.
     */
    @Transactional
    public void delete(long userId, AccountDeletion request) {
        User user = confirmed(userId, request.password());
        // Not a valid address, so nobody can register it.
        user.setEmail("deleted-" + user.getId());
        user.setFirstName("Smazaný");
        user.setLastName("účet");
        user.setPasswordHash("");
        user.setDeletedAt(Instant.now());
    }

    /** The signed-in user once the password is confirmed. A wrong one is 400, as 401 would sign the user out. */
    private User confirmed(long userId, String password) {
        User user = users.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Přihlaste se znovu."));
        attempts.attempt(user.getEmail());
        if (!matches(password, user)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Heslo není správné.");
        }
        attempts.succeeded(user.getEmail());
        return user;
    }

    private boolean matches(String password, User user) {
        return !tooLong(password) && passwordEncoder.matches(password, user.getPasswordHash());
    }

    /** BCrypt only handles 72 bytes. */
    private static boolean tooLong(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES;
    }
}
