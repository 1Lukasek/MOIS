package cz.fitplanner.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.repository.ExerciseRepository;
import cz.fitplanner.meals.service.MealPlanCatalog;
import cz.fitplanner.meals.service.MealService;
import cz.fitplanner.nutrition.service.NutritionTargetService;
import cz.fitplanner.profile.dto.ProfileDtos.Diet;
import cz.fitplanner.profile.dto.ProfileDtos.Goals;
import cz.fitplanner.profile.dto.ProfileDtos.Personal;
import cz.fitplanner.profile.dto.ProfileDtos.ProfileResponse;
import cz.fitplanner.profile.entity.Goal;
import cz.fitplanner.profile.service.ProfileService;
import cz.fitplanner.training.service.TrainingPlanService;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

/** What the model is told: the ranges it must stay in and the foods the database knows by name. */
@ExtendWith(MockitoExtension.class)
class AiPromptBuilderTest {

    @Mock
    private TrainingPlanService trainingPlanService;

    @Mock
    private MealService mealService;

    @Mock
    private ProfileService profileService;

    @Mock
    private NutritionTargetService nutritionTargetService;

    @Mock
    private ExerciseRepository exerciseRepository;

    private String prompt;

    @BeforeEach
    void setUp() {
        when(profileService.get(anyLong())).thenReturn(new ProfileResponse(
                new Personal("Jan", "Novák", "jan@example.test", null, null, null, null),
                new Goals(Goal.MAINTENANCE, null, null, null, null, Set.of(), false),
                new Diet("Bez omezení", 4, List.of(), List.of(), List.of())));
        when(nutritionTargetService.forUser(anyLong())).thenThrow(new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "x"));
        when(trainingPlanService.current(anyLong())).thenThrow(new ApiException(HttpStatus.NOT_FOUND, "x"));
        when(mealService.forDate(anyLong(), any())).thenReturn(List.of());
        when(exerciseRepository.findAll()).thenReturn(List.of());
        prompt = new AiPromptBuilder(trainingPlanService, mealService, profileService, nutritionTargetService,
                exerciseRepository, new MealPlanCatalog()).build(7, LocalDate.of(2026, 12, 8));
    }

    @Test
    void tellsTheModelWhatTheAmountOfAFoodIs() {
        assertTrue(prompt.contains("amountGrams is always the weight of the food in GRAMS, 5 to 1500."), prompt);
        assertTrue(prompt.contains("1 egg = 60 g"), prompt);
        assertTrue(prompt.contains("One portion with more than 1500 kcal is rejected."), prompt);
    }

    @Test
    void tellsTheModelTheRangesOfTheTrainingValuesAndTheirUnits() {
        assertTrue(prompt.contains("sets 1-10, reps 1-50, restSeconds 10-300."), prompt);
        assertTrue(prompt.contains("durationSeconds is in SECONDS: for TIMED 10-300 (one minute is 60), "
                + "for CARDIO 300-7200 (30 minutes is 1800)."), prompt);
        assertTrue(prompt.contains("Values outside these ranges are rejected."), prompt);
    }

    @Test
    void asksForTheCzechAndTheEnglishNameOfAFoodAndListsTheBasicFoods() {
        assertTrue(prompt.contains("\"foodQuery\": \"losos\", \"foodQueryEn\": \"salmon\""), prompt);
        assertTrue(prompt.contains("BASIC FOODS (Czech names the food database knows exactly): "), prompt);
        for (String name : List.of("Ovesné vločky", "Kuřecí prso", "Losos", "Rýže vařená", "Vejce")) {
            assertTrue(prompt.contains(name), name);
        }
        assertFalse(prompt.contains("always use simple 1-2 word English search terms"), prompt);
    }

    @Test
    void keepsTheIdsOutOfTheReply() {
        assertTrue(prompt.contains("Never mention ids in the reply"), prompt);
    }

    @Test
    void listsTheBasicFoodsInAFixedOrder() {
        assertTrue(prompt.indexOf("Avokádo") < prompt.indexOf("Vejce"), prompt);
    }
}
