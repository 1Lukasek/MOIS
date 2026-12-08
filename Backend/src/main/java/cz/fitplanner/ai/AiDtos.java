package cz.fitplanner.ai;

import com.fasterxml.jackson.annotation.JsonInclude;
import cz.fitplanner.meals.entity.MealType;
import cz.fitplanner.training.dto.TrainingDtos.ExerciseKind;
import cz.fitplanner.training.dto.TrainingDtos.Prescription;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import lombok.Builder;

/**
 * API shapes of the assistant. The assistant only proposes: POST /chat answers and lists the changes it suggests,
 * nothing is changed until the user confirms them with POST /apply. Texts are Czech.
 */
public final class AiDtos {

    /** Most changes one proposal, and so one confirmation, can hold. */
    static final int MAX_ACTIONS = 10;

    private AiDtos() {
    }

    /** GET /status: false while the assistant has no key for the model, so it can't answer. */
    public record StatusResponse(boolean configured) {
    }

    /** A message of the conversation so far. role is "user" or "assistant". */
    public record HistoryMessage(
            @NotNull(message = "Chybí autor zprávy.")
            @Pattern(regexp = "user|assistant", message = "Neplatný autor zprávy.")
            String role,
            @NotBlank(message = "Zpráva v historii nesmí být prázdná.")
            @Size(max = 4000, message = "Zpráva v historii může mít nejvýše 4000 znaků.")
            String text) {
    }

    /**
     * The server keeps no conversation: history is what the client sends again (oldest first), only the last few
     * messages are passed to the model. selectedDate is the day the user has open, the default day of meals.
     */
    public record ChatRequest(
            @NotBlank(message = "Zpráva nesmí být prázdná.")
            @Size(max = 2000, message = "Zpráva může mít nejvýše 2000 znaků.")
            String message,
            LocalDate selectedDate,
            @Size(max = 20, message = "Historie může mít nejvýše 20 zpráv.")
            List<@NotNull(message = "Neplatná zpráva v historii.") @Valid HistoryMessage> history) {
    }

    public enum ActionType {
        MOVE_WORKOUT, ADD_WORKOUT, DELETE_WORKOUT,
        ADD_EXERCISE, UPDATE_EXERCISE, REMOVE_EXERCISE,
        ADD_MEAL, REPLACE_MEAL, REMOVE_MEAL
    }

    /**
     * One change to the plan or the meals. Which fields are set depends on the type; the proposal fills them in
     * completely (foods are already chosen, meals say their day, type and time), /apply does no guessing.
     * weekday is ISO (1 = Monday). MOVE_WORKOUT onto a day that has a workout swaps the two.
     */
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AiAction(
            @NotNull(message = "Chybí typ změny.")
            ActionType type,
            Long dayId,
            Long itemId,
            Long mealId,
            @Min(value = 1, message = "Den musí být 1 až 7.")
            @Max(value = 7, message = "Den musí být 1 až 7.")
            Integer weekday,
            @Min(value = 1, message = "Den musí být 1 až 7.")
            @Max(value = 7, message = "Den musí být 1 až 7.")
            Integer targetWeekday,
            @Size(max = 100, message = "Název tréninku může mít nejvýše 100 znaků.")
            String title,
            @Size(max = 200, message = "Zaměření může mít nejvýše 200 znaků.")
            String focus,
            Integer exerciseId,
            ExerciseKind kind,
            @Valid Prescription prescription,
            LocalDate date,
            MealType mealType,
            LocalTime time,
            @Size(max = 64, message = "Neplatný kód potraviny.")
            String foodCode,
            @DecimalMin(value = "1.00", message = "Množství musí být 1 až 5000 g.")
            @DecimalMax(value = "5000.00", message = "Množství musí být 1 až 5000 g.")
            BigDecimal amountGrams) {
    }

    /** A suggested change: the action to send back to /apply when confirmed, and a line for the user to read. */
    public record ProposedAction(AiAction action, String summary) {
    }

    /** reply is the answer; proposal the changes it suggests (empty when it only answers), none of them made yet. */
    public record ChatResponse(String reply, List<ProposedAction> proposal) {
    }

    /** The changes the user confirmed. They are made all together or not at all. */
    public record ApplyRequest(
            @NotEmpty(message = "Není co provést.")
            @Size(max = MAX_ACTIONS, message = "Najednou lze provést nejvýše 10 změn.")
            List<@NotNull(message = "Neplatná změna.") @Valid AiAction> actions) {
    }

    public record ApplyResponse(int applied, boolean planUpdated, boolean mealsUpdated) {
    }
}
