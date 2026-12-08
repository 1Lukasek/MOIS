package cz.fitplanner.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cz.fitplanner.ai.GeminiClient.Turn;
import cz.fitplanner.common.ApiException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class GeminiClientTest {

    @Test
    void isNotConfiguredWithoutAKey() {
        assertFalse(new GeminiClient("", "model").isConfigured());
        assertFalse(new GeminiClient("   ", "model").isConfigured());
        assertFalse(new GeminiClient(null, "model").isConfigured());
        assertTrue(new GeminiClient("key", "model").isConfigured());
    }

    @Test
    void withoutAKeyTheUserIsNotToldAboutFilesOrVariables() {
        GeminiClient client = new GeminiClient("", "model");

        ApiException ex = assertThrows(ApiException.class,
                () -> client.completeJson("prompt", List.of(new Turn("user", "Ahoj"))));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        assertEquals(GeminiClient.NOT_CONFIGURED, ex.getMessage());
        assertFalse(ex.getMessage().contains(".env"));
        assertFalse(ex.getMessage().contains("GEMINI"));
    }

    @Test
    void theMessagesForTheUserNameNoSetup() {
        for (String message : List.of(GeminiClient.NOT_CONFIGURED, GeminiClient.UNAVAILABLE, GeminiClient.BUSY,
                GeminiClient.NO_ANSWER, GeminiClient.TIMEOUT)) {
            assertFalse(message.contains(".env") || message.contains("GEMINI") || message.contains("API"), message);
        }
    }
}
