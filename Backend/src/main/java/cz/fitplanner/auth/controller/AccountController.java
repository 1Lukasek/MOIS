package cz.fitplanner.auth.controller;

import cz.fitplanner.auth.dto.AuthDtos.AccountDeletion;
import cz.fitplanner.auth.dto.AuthDtos.PasswordChange;
import cz.fitplanner.auth.dto.AuthDtos.TokenResponse;
import cz.fitplanner.auth.security.CurrentUser;
import cz.fitplanner.auth.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Changes to the signed-in account. Not under /api/auth, which needs no token. */
@RestController
@RequestMapping("/api/account")
@RequiredArgsConstructor
public class AccountController {

    private final AuthService authService;

    @PutMapping("/password")
    public TokenResponse changePassword(Authentication auth, @Valid @RequestBody PasswordChange body) {
        return authService.changePassword(CurrentUser.id(auth), body);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Authentication auth, @Valid @RequestBody AccountDeletion body) {
        authService.delete(CurrentUser.id(auth), body);
    }
}
