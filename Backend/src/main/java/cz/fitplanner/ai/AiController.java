package cz.fitplanner.ai;

import cz.fitplanner.ai.AiDtos.ChatRequest;
import cz.fitplanner.ai.AiDtos.ChatResponse;
import cz.fitplanner.auth.security.CurrentUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiController {

    private final AiAssistantService aiAssistant;

    @PostMapping("/chat")
    public ChatResponse chat(Authentication authentication, @Valid @RequestBody ChatRequest request) {
        return aiAssistant.handle(CurrentUser.id(authentication), request);
    }
}