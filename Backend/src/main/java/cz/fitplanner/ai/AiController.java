package cz.fitplanner.ai;

import cz.fitplanner.ai.AiDtos.ApplyRequest;
import cz.fitplanner.ai.AiDtos.ApplyResponse;
import cz.fitplanner.ai.AiDtos.ChatRequest;
import cz.fitplanner.ai.AiDtos.ChatResponse;
import cz.fitplanner.ai.AiDtos.StatusResponse;
import cz.fitplanner.auth.security.CurrentUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiController {

    private final AiAssistantService aiAssistant;
    private final AiActionExecutor executor;

    /** Whether the assistant can answer at all, so the UI can say so before the user writes. */
    @GetMapping("/status")
    public StatusResponse status() {
        return aiAssistant.status();
    }

    /** Answers and proposes changes; nothing is changed. */
    @PostMapping("/chat")
    public ChatResponse chat(Authentication authentication, @Valid @RequestBody ChatRequest request) {
        return aiAssistant.chat(CurrentUser.id(authentication), request);
    }

    /** Makes the confirmed changes, all or none. */
    @PostMapping("/apply")
    public ApplyResponse apply(Authentication authentication, @Valid @RequestBody ApplyRequest request) {
        return executor.apply(CurrentUser.id(authentication), request.actions());
    }
}
