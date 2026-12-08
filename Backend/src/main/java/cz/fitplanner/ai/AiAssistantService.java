package cz.fitplanner.ai;

import cz.fitplanner.ai.AiDtos.ChatRequest;
import cz.fitplanner.ai.AiDtos.ChatResponse;
import cz.fitplanner.ai.AiDtos.HistoryMessage;
import cz.fitplanner.ai.AiDtos.StatusResponse;
import cz.fitplanner.ai.GeminiClient.Turn;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.stereotype.Service;

/**
 * The assistant answers in natural language and suggests changes to the plan and the meals, but never makes them:
 * the answer carries a proposal the user confirms (see {@link AiActionExecutor}). The model only knows the last few
 * messages the client sends again, nothing of the conversation is stored.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AiAssistantService {

    static final int HISTORY_MESSAGES = 8;
    static final int HISTORY_MESSAGE_CHARS = 1500;
    static final String BROKEN_ANSWER =
            "Omlouvám se, odpověď asistenta se nepodařilo zpracovat. Zkuste zprávu napsat jinak.";

    private final GeminiClient gemini;
    private final AiPromptBuilder promptBuilder;
    private final AiProposalBuilder proposalBuilder;

    public StatusResponse status() {
        return new StatusResponse(gemini.isConfigured());
    }

    public ChatResponse chat(long userId, ChatRequest request) {
        LocalDate date = request.selectedDate() != null ? request.selectedDate() : LocalDate.now();
        String raw = gemini.completeJson(promptBuilder.build(userId, date), turns(request.history(), request.message()));

        Map<String, Object> answer = parse(raw);
        if (answer == null) {
            return new ChatResponse(BROKEN_ANSWER, List.of());
        }

        AiProposalBuilder.Result proposal = proposalBuilder.build(userId, date, answer.get("actions"));
        String reply = answer.get("reply") == null ? "" : answer.get("reply").toString().trim();
        if (reply.isEmpty()) {
            reply = proposal.items().isEmpty() ? "Rozumím." : "Navrhuji tyto změny.";
        }
        if (!proposal.problems().isEmpty()) {
            reply += "\n\nUpozornění: " + String.join(" ", proposal.problems());
        }
        return new ChatResponse(reply, proposal.items());
    }

    /** The last messages of the history and the new one, as the model wants them: user first, roles alternating. */
    static List<Turn> turns(List<HistoryMessage> history, String message) {
        List<Turn> turns = new ArrayList<>();
        if (history != null) {
            for (HistoryMessage past : history.subList(Math.max(0, history.size() - HISTORY_MESSAGES), history.size())) {
                String text = abbreviate(past.text().trim());
                if (!text.isEmpty()) {
                    add(turns, "assistant".equals(past.role()) ? "model" : "user", text);
                }
            }
        }
        add(turns, "user", message.trim());
        while ("model".equals(turns.get(0).role())) {
            turns.remove(0);
        }
        return turns;
    }

    /** Messages of the same author in a row (e.g. after an error) are joined into one. */
    private static void add(List<Turn> turns, String role, String text) {
        if (!turns.isEmpty() && turns.get(turns.size() - 1).role().equals(role)) {
            Turn last = turns.remove(turns.size() - 1);
            turns.add(new Turn(role, last.text() + "\n\n" + text));
        } else {
            turns.add(new Turn(role, text));
        }
    }

    private static String abbreviate(String text) {
        return text.length() <= HISTORY_MESSAGE_CHARS ? text : text.substring(0, HISTORY_MESSAGE_CHARS) + "…";
    }

    /** The JSON object of the answer, null when there is none. */
    static Map<String, Object> parse(String raw) {
        String json = raw.trim();
        if (json.startsWith("```")) {
            // Some answers come wrapped in a Markdown code fence.
            int start = json.indexOf('\n');
            int end = json.lastIndexOf("```");
            if (start > 0 && end > start) {
                json = json.substring(start + 1, end).trim();
            }
        }
        try {
            return JsonParserFactory.getJsonParser().parseMap(json);
        } catch (RuntimeException ex) {
            log.warn("The answer of the model is not a JSON object: {}", raw.length() <= 300 ? raw : raw.substring(0, 300) + "...");
            return null;
        }
    }
}
