package cz.fitplanner.auth.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import cz.fitplanner.auth.service.AccountService;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;

class SecurityConfigTest {

    private final AccountService accounts = mock(AccountService.class);
    private final OAuth2TokenValidator<Jwt> validator = SecurityConfig.currentAccount(accounts);

    private static Jwt.Builder token() {
        return Jwt.withTokenValue("token").header("alg", "HS256").subject("7");
    }

    @Test
    void theTokensVersionIsCheckedAgainstTheAccount() {
        when(accounts.acceptsToken(7L, 2)).thenReturn(true);

        assertFalse(validator.validate(token().claim("ver", 2L).build()).hasErrors());
        assertTrue(validator.validate(token().claim("ver", 1L).build()).hasErrors());
    }

    @Test
    void aTokenIssuedWithoutAVersionCountsAsTheFirstOne() {
        when(accounts.acceptsToken(7L, 0)).thenReturn(true);

        assertFalse(validator.validate(token().build()).hasErrors());
    }
}
