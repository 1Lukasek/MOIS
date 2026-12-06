package cz.fitplanner.ai;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

public final class AiDtos {

    private AiDtos() {
    }

    public record ChatRequest(
            @NotBlank(message = "Zpráva nesmí být prázdná.")
            @Size(max = 2000, message = "Zpráva může mít nejvýše 2000 znaků.")
            String message,
            LocalDate selectedDate) {
    }

    public record ChatResponse(
            String reply,
            boolean planUpdated,
            boolean mealsUpdated,
            List<String> actions) {
    }
}