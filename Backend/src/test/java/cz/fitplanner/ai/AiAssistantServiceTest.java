package cz.fitplanner.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cz.fitplanner.ai.AiDtos.ActionType;
import cz.fitplanner.ai.AiDtos.AiAction;
import cz.fitplanner.ai.AiDtos.ChatRequest;
import cz.fitplanner.ai.AiDtos.ChatResponse;
import cz.fitplanner.ai.AiDtos.HistoryMessage;
import cz.fitplanner.ai.GeminiClient.Turn;
import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.dto.ExerciseDtos.ExerciseSummary;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.foods.dto.FoodDto;
import cz.fitplanner.foods.dto.FoodSearchResponse;
import cz.fitplanner.foods.dto.FoodSearchResponse.FoodSearchResult;
import cz.fitplanner.foods.service.FoodService;
import cz.fitplanner.meals.dto.MealDtos.MealResponse;
import cz.fitplanner.meals.entity.MealType;
import cz.fitplanner.meals.service.MealService;
import cz.fitplanner.profile.dto.ProfileDtos.Diet;
import cz.fitplanner.profile.dto.ProfileDtos.Goals;
import cz.fitplanner.profile.dto.ProfileDtos.Personal;
import cz.fitplanner.profile.dto.ProfileDtos.ProfileResponse;
import cz.fitplanner.profile.entity.Goal;
import cz.fitplanner.profile.service.ProfileService;
import cz.fitplanner.training.dto.TrainingDtos.DayResponse;
import cz.fitplanner.training.dto.TrainingDtos.ExerciseItem;
import cz.fitplanner.training.dto.TrainingDtos.ExerciseKind;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.dto.TrainingDtos.Prescription;
import cz.fitplanner.training.entity.ExerciseRole;
import cz.fitplanner.training.service.TrainingPlanService;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

/** The assistant with a fake model: what it proposes for what the model answers, and that it changes nothing. */
@ExtendWith(MockitoExtension.class)
class AiAssistantServiceTest {

    private static final long USER = 7;
    private static final LocalDate DATE = LocalDate.of(2026, 12, 8);

    @Mock
    private GeminiClient gemini;

    @Mock
    private AiPromptBuilder promptBuilder;

    @Mock
    private TrainingPlanService trainingPlanService;

    @Mock
    private MealService mealService;

    @Mock
    private FoodService foodService;

    @Mock
    private ProfileService profileService;

    @Mock
    private ExerciseService exerciseService;

    @Captor
    private ArgumentCaptor<List<Turn>> turns;

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    private AiAssistantService service;

    @BeforeEach
    void setUp() {
        AiProposalBuilder proposals = new AiProposalBuilder(trainingPlanService, mealService, foodService,
                profileService, exerciseService, validator);
        service = new AiAssistantService(gemini, promptBuilder, proposals);
        lenient().when(promptBuilder.build(anyLong(), any())).thenReturn("prompt");
    }

    // ---- workouts

    @Test
    void proposesMovingAWorkoutToAFreeDayWithoutChangingAnything() {
        plan(day(10, 1, "Push", false), day(11, 3, "Pull", false));
        answer("""
                {"reply": "Navrhuji přesunout Push na pátek.",
                 "actions": [{"type": "MOVE_WORKOUT", "dayId": 10, "targetWeekday": 5}]}""");

        ChatResponse response = chat("Přesuň push na pátek");

        assertEquals("Navrhuji přesunout Push na pátek.", response.reply());
        assertEquals(1, response.proposal().size());
        AiAction action = response.proposal().get(0).action();
        assertEquals(ActionType.MOVE_WORKOUT, action.type());
        assertEquals(10L, action.dayId());
        assertEquals(5, action.targetWeekday());
        assertEquals("Přesunout trénink „Push“: pondělí → pátek", response.proposal().get(0).summary());
        verify(mealService, never()).create(anyLong(), any());
        verify(mealService, never()).delete(anyLong(), anyLong());
    }

    @Test
    void saysWhenMovingOntoATakenDayWillSwapTheTwoWorkouts() {
        plan(day(10, 1, "Push", false), day(11, 5, "Pull", false));
        answer("""
                {"reply": "Navrhuji je prohodit.",
                 "actions": [{"type": "MOVE_WORKOUT", "dayId": 10, "targetWeekday": 5}]}""");

        ChatResponse response = chat("Dej push na pátek");

        assertEquals(1, response.proposal().size());
        assertEquals("Přesunout trénink „Push“: pondělí → pátek; trénink „Pull“ se prohodí na pondělí",
                response.proposal().get(0).summary());
    }

    @Test
    void doesNotProposeASwapWhenEveryWeekdayIsTaken() {
        plan(day(1, 1, "A", false), day(2, 2, "B", false), day(3, 3, "C", false), day(4, 4, "D", false),
                day(5, 5, "E", false), day(6, 6, "F", false), day(7, 7, "G", false));
        answer("""
                {"reply": "Navrhuji to.",
                 "actions": [{"type": "MOVE_WORKOUT", "dayId": 1, "targetWeekday": 2}]}""");

        ChatResponse response = chat("Přesuň A na úterý");

        assertTrue(response.proposal().isEmpty());
        assertTrue(response.reply().contains("Všechny dny v týdnu jsou obsazené"));
    }

    @Test
    void doesNotProposeChangesToTodaysLockedWorkout() {
        plan(day(10, 1, "Push", true));
        answer("""
                {"reply": "Navrhuji smazat Push.",
                 "actions": [{"type": "DELETE_WORKOUT", "dayId": 10}]}""");

        ChatResponse response = chat("Smaž push");

        assertTrue(response.proposal().isEmpty());
        assertTrue(response.reply().contains("zamčený"));
    }

    @Test
    void proposesAddingAWorkoutOnAFreeDayAndRefusesATakenOne() {
        plan(day(10, 1, "Push", false));
        answer("""
                {"reply": "Navrhuji dva tréninky.",
                 "actions": [
                   {"type": "ADD_WORKOUT", "weekday": 3, "title": "Upper Body", "focus": "Hrudník a záda"},
                   {"type": "ADD_WORKOUT", "weekday": 1, "title": "Legs"}]}""");

        ChatResponse response = chat("Přidej tréninky");

        assertEquals(1, response.proposal().size());
        assertEquals("Přidat trénink „Upper Body“ (středa), zaměření: Hrudník a záda",
                response.proposal().get(0).summary());
        assertTrue(response.reply().contains("V den „pondělí“ už trénink máte."));
    }

    @Test
    void reportsThatThereIsNoPlanToChange() {
        when(trainingPlanService.current(USER)).thenThrow(new ApiException(HttpStatus.NOT_FOUND, "Zatím nemáte žádný plán."));
        answer("""
                {"reply": "Navrhuji přidat trénink.",
                 "actions": [{"type": "ADD_WORKOUT", "weekday": 3, "title": "Upper"}]}""");

        ChatResponse response = chat("Přidej trénink");

        assertTrue(response.proposal().isEmpty());
        assertTrue(response.reply().contains("Nemáte tréninkový plán"));
    }

    // ---- exercises

    @Test
    void proposesAnExerciseWithTheValuesTheModelGave() {
        plan(day(10, 1, "Push", false));
        when(exerciseService.summaries(List.of(74))).thenReturn(Map.of(74, summary(74, "Bench press")));
        answer("""
                {"reply": "Navrhuji bench press.",
                 "actions": [{"type": "ADD_EXERCISE", "dayId": 10, "exerciseId": 74, "kind": "REPS",
                              "sets": 4, "repsMin": 6, "repsMax": 8, "restSeconds": 90}]}""");

        ChatResponse response = chat("Přidej bench press");

        AiAction action = response.proposal().get(0).action();
        assertEquals(ActionType.ADD_EXERCISE, action.type());
        assertEquals(74, action.exerciseId());
        assertEquals(ExerciseKind.REPS, action.kind());
        assertEquals(new Prescription(4, 6, 8, 90, null), action.prescription());
        assertEquals("Přidat do tréninku „Push“ cvik „Bench press“: 4 × 6–8, pauza 90 s",
                response.proposal().get(0).summary());
    }

    @Test
    void fillsInDefaultsForTimedAndCardioExercises() {
        plan(day(10, 1, "Push", false));
        when(exerciseService.summaries(List.of(90))).thenReturn(Map.of(90, summary(90, "Plank")));
        when(exerciseService.summaries(List.of(91))).thenReturn(Map.of(91, summary(91, "Běh")));
        answer("""
                {"reply": "Navrhuji dva cviky.",
                 "actions": [{"type": "ADD_EXERCISE", "dayId": 10, "exerciseId": 90, "kind": "TIMED"},
                             {"type": "ADD_EXERCISE", "dayId": 10, "exerciseId": 91, "kind": "CARDIO"}]}""");

        ChatResponse response = chat("Přidej plank a běh");

        assertEquals("Přidat do tréninku „Push“ cvik „Plank“: 3 × 45 s, pauza 45 s", response.proposal().get(0).summary());
        assertEquals("Přidat do tréninku „Push“ cvik „Běh“: 10 min", response.proposal().get(1).summary());
        assertEquals(new Prescription(1, null, null, 0, 600), response.proposal().get(1).action().prescription());
    }

    @Test
    void dropsAnExerciseThatIsNotInTheCatalog() {
        plan(day(10, 1, "Push", false));
        when(exerciseService.summaries(List.of(9999))).thenReturn(Map.of());
        answer("""
                {"reply": "Navrhuji cvik.",
                 "actions": [{"type": "ADD_EXERCISE", "dayId": 10, "exerciseId": 9999, "kind": "REPS"}]}""");

        ChatResponse response = chat("Přidej cvik");

        assertTrue(response.proposal().isEmpty());
        assertTrue(response.reply().contains("v katalogu neexistuje"));
    }

    @Test
    void dropsValuesOutsideTheLimitsOfThePlanEditing() {
        plan(day(10, 1, "Push", false));
        when(exerciseService.summaries(List.of(74))).thenReturn(Map.of(74, summary(74, "Bench press")));
        answer("""
                {"reply": "Navrhuji hodně sérií.",
                 "actions": [{"type": "ADD_EXERCISE", "dayId": 10, "exerciseId": 74, "kind": "REPS", "sets": 50}]}""");

        ChatResponse response = chat("Přidej 50 sérií");

        assertTrue(response.proposal().isEmpty());
        assertTrue(response.reply().contains("Série musí být 1 až 10."));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            REPS  | "repsMin": 8, "repsMax": 60 | Opakování (60) jsou mimo rozumný rozsah 1–50.
            REPS  | "restSeconds": 2            | Pauza (2 s) je mimo rozumný rozsah 10–300 s.
            REPS  | "restSeconds": 900          | Pauza (900 s) je mimo rozumný rozsah 10–300 s.
            TIMED | "durationSeconds": 3        | Délka cviku (3 s) je mimo rozumný rozsah 10–300 s.
            TIMED | "durationSeconds": 5400     | Délka cviku (90 min) je mimo rozumný rozsah 10–300 s.
            TIMED | "restSeconds": 1            | Pauza (1 s) je mimo rozumný rozsah 10–300 s.
            CARDIO | "durationSeconds": 30      | Kardio musí trvat alespoň minutu.
            CARDIO | "durationSeconds": 120     | Délka kardia (2 min) je mimo rozumný rozsah 5–120 min.
            CARDIO | "durationSeconds": 28800   | Délka kardia (480 min) je mimo rozumný rozsah 5–120 min.
            """)
    void dropsExerciseValuesThatCanOnlyBeAMistake(String kind, String values, String message) {
        plan(day(10, 1, "Push", false));
        when(exerciseService.summaries(List.of(74))).thenReturn(Map.of(74, summary(74, "Cvik")));
        answer("""
                {"reply": "Navrhuji cvik.",
                 "actions": [{"type": "ADD_EXERCISE", "dayId": 10, "exerciseId": 74, "kind": "%s", %s}]}"""
                .formatted(kind, values));

        ChatResponse response = chat("Přidej cvik");

        assertTrue(response.proposal().isEmpty());
        assertTrue(response.reply().contains(message), response.reply());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            REPS   | "repsMin": 1, "repsMax": 50, "restSeconds": 10
            REPS   | "sets": 10, "restSeconds": 300
            TIMED  | "durationSeconds": 10
            TIMED  | "durationSeconds": 300
            CARDIO | "durationSeconds": 300
            CARDIO | "durationSeconds": 7200
            """)
    void acceptsExerciseValuesAtTheEdgesOfTheRanges(String kind, String values) {
        plan(day(10, 1, "Push", false));
        when(exerciseService.summaries(List.of(74))).thenReturn(Map.of(74, summary(74, "Cvik")));
        answer("""
                {"reply": "Navrhuji cvik.",
                 "actions": [{"type": "ADD_EXERCISE", "dayId": 10, "exerciseId": 74, "kind": "%s", %s}]}"""
                .formatted(kind, values));

        ChatResponse response = chat("Přidej cvik");

        assertEquals(1, response.proposal().size(), response.reply());
    }

    @Test
    void updateDoesNotJudgeWhatTheModelLeavesAsItIs() {
        // The plan editing allows a pause of 600 s; the assistant would not propose it, but it did not here.
        plan(day(10, 1, "Push", false, item(55, "Bench press", ExerciseRole.ACCESSORY, 3, 8, 12, 600, null)));
        answer("""
                {"reply": "Navrhuji 4 série.",
                 "actions": [{"type": "UPDATE_EXERCISE", "dayId": 10, "itemId": 55, "sets": 4, "restSeconds": 600}]}""");

        ChatResponse response = chat("Dej tomu čtyři série");

        assertEquals(new Prescription(4, 8, 12, 600, null), response.proposal().get(0).action().prescription());
    }

    @Test
    void updateDropsANewValueThatCanOnlyBeAMistake() {
        plan(day(10, 1, "Push", false, item(55, "Bench press", ExerciseRole.ACCESSORY, 3, 8, 12, 60, null)));
        answer("""
                {"reply": "Navrhuji kratší pauzu.",
                 "actions": [{"type": "UPDATE_EXERCISE", "dayId": 10, "itemId": 55, "restSeconds": 2}]}""");

        ChatResponse response = chat("Pauza dvě minuty");

        assertTrue(response.proposal().isEmpty());
        assertTrue(response.reply().contains("Pauza (2 s) je mimo rozumný rozsah 10–300 s."), response.reply());
    }

    @Test
    void updateChangesOnlyWhatTheModelSaysAndKeepsTheRest() {
        plan(day(10, 1, "Push", false, item(55, "Bench press", ExerciseRole.ACCESSORY, 3, 8, 12, 60, null)));
        answer("""
                {"reply": "Navrhuji 4 série.",
                 "actions": [{"type": "UPDATE_EXERCISE", "dayId": 10, "itemId": 55, "sets": 4}]}""");

        ChatResponse response = chat("Dej tomu čtyři série");

        assertEquals(new Prescription(4, 8, 12, 60, null), response.proposal().get(0).action().prescription());
        assertEquals("Upravit cvik „Bench press“ v tréninku „Push“: 3 × 8–12, pauza 60 s → 4 × 8–12, pauza 60 s",
                response.proposal().get(0).summary());
    }

    @Test
    void updateKeepsTheKindOfTheExerciseAndIgnoresTheKindOfTheModel() {
        plan(day(10, 1, "Core", false, item(56, "Plank", ExerciseRole.TIMED, 3, null, null, 45, 30)));
        answer("""
                {"reply": "Navrhuji 60 s.",
                 "actions": [{"type": "UPDATE_EXERCISE", "dayId": 10, "itemId": 56, "kind": "REPS",
                              "sets": 3, "repsMin": 8, "repsMax": 12, "durationSeconds": 60}]}""");

        ChatResponse response = chat("Plank na minutu");

        assertEquals(new Prescription(3, null, null, 45, 60), response.proposal().get(0).action().prescription());
    }

    @Test
    void dropsAnUpdateThatChangesNothing() {
        plan(day(10, 1, "Push", false, item(55, "Bench press", ExerciseRole.ACCESSORY, 3, 8, 12, 60, null)));
        answer("""
                {"reply": "Navrhuji 3 série.",
                 "actions": [{"type": "UPDATE_EXERCISE", "dayId": 10, "itemId": 55, "sets": 3}]}""");

        ChatResponse response = chat("Tři série");

        assertTrue(response.proposal().isEmpty());
        assertTrue(response.reply().contains("už je tak nastavený"));
    }

    @Test
    void dropsAReferenceToAnExerciseThatIsNotInTheWorkout() {
        plan(day(10, 1, "Push", false, item(55, "Bench press", ExerciseRole.ACCESSORY, 3, 8, 12, 60, null)));
        answer("""
                {"reply": "Navrhuji odebrat cvik.",
                 "actions": [{"type": "REMOVE_EXERCISE", "dayId": 10, "itemId": 999}]}""");

        ChatResponse response = chat("Odeber cvik");

        assertTrue(response.proposal().isEmpty());
        assertTrue(response.reply().contains("v tréninku „Push“ není"));
    }

    @Test
    void proposesRemovingAnExercise() {
        plan(day(10, 1, "Push", false, item(55, "Bench press", ExerciseRole.ACCESSORY, 3, 8, 12, 60, null)));
        answer("""
                {"reply": "Navrhuji odebrat cvik.",
                 "actions": [{"type": "REMOVE_EXERCISE", "dayId": 10, "itemId": 55}]}""");

        ChatResponse response = chat("Odeber bench press");

        assertEquals("Odebrat cvik „Bench press“ z tréninku „Push“", response.proposal().get(0).summary());
    }

    // ---- meals

    @Test
    void choosesTheFoodWhenProposingSoTheUserSeesIt() {
        when(profileService.get(USER)).thenReturn(profile("milk"));
        when(foodService.search("salmon", List.of("milk"), 0, 5)).thenReturn(hits("111", "222"));
        when(foodService.get("111")).thenThrow(new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "incomplete"));
        when(foodService.get("222")).thenReturn(food("222", "Losos", 208));
        answer("""
                {"reply": "Navrhuji k obědu lososa.",
                 "actions": [{"type": "ADD_MEAL", "mealType": "LUNCH", "foodQuery": "salmon", "amountGrams": 150}]}""");

        ChatResponse response = chat("Přidej k obědu lososa");

        AiAction action = response.proposal().get(0).action();
        assertEquals(ActionType.ADD_MEAL, action.type());
        assertEquals("222", action.foodCode());
        assertEquals(DATE, action.date());
        assertEquals(MealType.LUNCH, action.mealType());
        assertEquals(LocalTime.of(13, 0), action.time());
        assertEquals(0, BigDecimal.valueOf(150).compareTo(action.amountGrams()));
        assertEquals("Přidat k obědu (8. 12., 13:00): Losos, 150 g, 312 kcal", response.proposal().get(0).summary());
        verify(mealService, never()).create(anyLong(), any());
    }

    @Test
    void reportsAFoodThatIsNotInTheDatabaseInsteadOfProposingIt() {
        when(profileService.get(USER)).thenReturn(profile());
        when(foodService.search(eq("xyzzy"), any(), eq(0), eq(5))).thenReturn(hits());
        answer("""
                {"reply": "Navrhuji přidat jídlo.",
                 "actions": [{"type": "ADD_MEAL", "mealType": "DINNER", "foodQuery": "xyzzy"}]}""");

        ChatResponse response = chat("Přidej xyzzy");

        assertTrue(response.proposal().isEmpty());
        assertTrue(response.reply().contains("Potravinu „xyzzy“ jsem v databázi nenašel."));
        verify(mealService, never()).create(anyLong(), any());
    }

    @Test
    void replacesAMealInTheSameSlotAndKeepsItsAmount() {
        when(mealService.forDate(USER, DATE)).thenReturn(List.of(meal(34, MealType.DINNER, "Kuřecí prsa", 200)));
        when(profileService.get(USER)).thenReturn(profile());
        when(foodService.search(eq("tofu"), any(), eq(0), eq(5))).thenReturn(hits("333"));
        when(foodService.get("333")).thenReturn(food("333", "Tofu", 120));
        answer("""
                {"reply": "Navrhuji tofu.",
                 "actions": [{"type": "REPLACE_MEAL", "mealId": 34, "newFoodQuery": "tofu"}]}""");

        ChatResponse response = chat("Nahraď kuře tofu");

        AiAction action = response.proposal().get(0).action();
        assertEquals(ActionType.REPLACE_MEAL, action.type());
        assertEquals(34L, action.mealId());
        assertEquals(MealType.DINNER, action.mealType());
        assertEquals(LocalTime.of(19, 0), action.time());
        assertEquals(DATE, action.date());
        assertEquals("333", action.foodCode());
        assertEquals(0, BigDecimal.valueOf(200).compareTo(action.amountGrams()));
        assertEquals("Nahradit „Kuřecí prsa“ (200 g, k večeři) za „Tofu“: 200 g, 240 kcal",
                response.proposal().get(0).summary());
    }

    @Test
    void dropsAMealThatIsNotInTheDay() {
        when(mealService.forDate(USER, DATE)).thenReturn(List.of());
        answer("""
                {"reply": "Navrhuji odebrat jídlo.",
                 "actions": [{"type": "REMOVE_MEAL", "mealId": 34}]}""");

        ChatResponse response = chat("Odeber jídlo");

        assertTrue(response.proposal().isEmpty());
        assertTrue(response.reply().contains("v jídelníčku na 8. 12. není"));
        verify(mealService, never()).delete(anyLong(), anyLong());
    }

    @Test
    void proposesRemovingAMeal() {
        when(mealService.forDate(USER, DATE)).thenReturn(List.of(meal(34, MealType.SNACK, "Jablko", 180)));
        answer("""
                {"reply": "Navrhuji odebrat jablko.",
                 "actions": [{"type": "REMOVE_MEAL", "mealId": 34}]}""");

        ChatResponse response = chat("Odeber jablko");

        assertEquals("Odebrat z jídelníčku: Jablko, 180 g (ke svačině, 8. 12.)", response.proposal().get(0).summary());
        assertEquals(34L, response.proposal().get(0).action().mealId());
        verify(mealService, never()).delete(anyLong(), anyLong());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "2", "4.9", "1501", "5000", "90000"})
    void dropsAMealAmountThatCanOnlyBeAMistake(String grams) {
        answer("""
                {"reply": "Navrhuji rýži.",
                 "actions": [{"type": "ADD_MEAL", "foodQuery": "rýže", "amountGrams": %s}]}""".formatted(grams));

        ChatResponse response = chat("Přidej rýži");

        assertTrue(response.proposal().isEmpty());
        assertTrue(response.reply().contains("je mimo rozumný rozsah 5–1500 g."), response.reply());
        // The amount is judged before anything is looked up.
        verify(foodService, never()).search(any(), any(), anyInt(), anyInt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"5", "60", "1500", "\"150\""})
    void acceptsAnAmountThatCanBeAPortion(String grams) {
        when(profileService.get(USER)).thenReturn(profile());
        when(foodService.search(eq("okurka"), any(), eq(0), eq(5))).thenReturn(hitsNamed("1", "Okurka"));
        when(foodService.get("1")).thenReturn(food("1", "Okurka", 15, 0.7, 3.6, 0.1));
        answer("""
                {"reply": "Navrhuji okurku.",
                 "actions": [{"type": "ADD_MEAL", "foodQuery": "okurka", "amountGrams": %s}]}""".formatted(grams));

        ChatResponse response = chat("Přidej okurku");

        assertEquals(1, response.proposal().size(), response.reply());
    }

    @Test
    void dropsAPortionWithMoreEnergyThanOneFoodCanBe() {
        when(profileService.get(USER)).thenReturn(profile());
        when(foodService.search(eq("olivový olej"), any(), eq(0), eq(5))).thenReturn(hitsNamed("1", "Olivový olej"));
        when(foodService.get("1")).thenReturn(food("1", "Olivový olej", 884, 0, 0, 100));
        answer("""
                {"reply": "Navrhuji olej.",
                 "actions": [{"type": "ADD_MEAL", "foodQuery": "olivový olej", "amountGrams": 200}]}""");

        ChatResponse response = chat("Přidej 200 g oleje");

        assertTrue(response.proposal().isEmpty());
        assertTrue(response.reply().contains("„Olivový olej“ v množství 200 g má 1768 kcal"), response.reply());
        assertTrue(response.reply().contains("nejvýše 1500 kcal"), response.reply());
    }

    @Test
    void takesTheFoodThatIsNamedInsteadOfTheFirstOneTheSearchFinds() {
        when(profileService.get(USER)).thenReturn(profile());
        when(foodService.search(eq("ovesné vločky"), any(), eq(0), eq(5)))
                .thenReturn(hitsNamed("111", "Alpro oat drink", "catalog:oats", "Ovesné vločky"));
        when(foodService.get("catalog:oats")).thenReturn(food("catalog:oats", "Ovesné vločky", 389, 16.9, 66.3, 6.9));
        answer("""
                {"reply": "Navrhuji ovesné vločky.",
                 "actions": [{"type": "ADD_MEAL", "mealType": "BREAKFAST", "foodQuery": "ovesné vločky",
                              "foodQueryEn": "oats", "amountGrams": 80}]}""");

        ChatResponse response = chat("Přidej ke snídani 80 g ovesných vloček");

        assertEquals("catalog:oats", response.proposal().get(0).action().foodCode());
        assertEquals("Přidat ke snídani (8. 12., 08:00): Ovesné vločky, 80 g, 311 kcal",
                response.proposal().get(0).summary());
        // The oat drink is not even looked at, and the English name is not needed.
        verify(foodService, never()).get("111");
        verify(foodService, never()).search(eq("oats"), any(), anyInt(), anyInt());
    }

    @Test
    void matchesTheNameWithoutCaseAndDiacritics() {
        when(profileService.get(USER)).thenReturn(profile());
        when(foodService.search(eq("ryze"), any(), eq(0), eq(5))).thenReturn(hitsNamed("1", "Špatná", "2", "Rýže vařená"));
        when(foodService.get("2")).thenReturn(food("2", "Rýže vařená", 130, 2.7, 28, 0.3));
        answer("""
                {"reply": "Navrhuji rýži.",
                 "actions": [{"type": "ADD_MEAL", "foodQuery": "ryze", "amountGrams": 200}]}""");

        ChatResponse response = chat("Přidej rýži");

        assertEquals("2", response.proposal().get(0).action().foodCode());
    }

    @Test
    void triesTheEnglishNameWhenNoHitOfTheCzechOneIsNamedLikeIt() {
        when(profileService.get(USER)).thenReturn(profile());
        when(foodService.search(eq("kuřecí prsa"), any(), eq(0), eq(5))).thenReturn(hitsNamed("1", "Kuřecí prsní šunka"));
        when(foodService.search(eq("chicken breast"), any(), eq(0), eq(5))).thenReturn(hitsNamed("2", "Chicken breast fillet"));
        when(foodService.get("2")).thenReturn(food("2", "Chicken breast fillet", 120, 22.5, 0, 2.6));
        answer("""
                {"reply": "Navrhuji kuře.",
                 "actions": [{"type": "ADD_MEAL", "foodQuery": "kuřecí prsa", "foodQueryEn": "chicken breast",
                              "amountGrams": 150}]}""");

        ChatResponse response = chat("Přidej kuřecí prsa");

        assertEquals("2", response.proposal().get(0).action().foodCode());
        verify(foodService, never()).get("1");
    }

    @Test
    void usesTheEnglishNameAloneWhenTheModelGivesNoCzechOne() {
        when(profileService.get(USER)).thenReturn(profile());
        when(foodService.search(eq("tofu"), any(), eq(0), eq(5))).thenReturn(hitsNamed("1", "Tofu uzené"));
        when(foodService.get("1")).thenReturn(food("1", "Tofu uzené", 170, 16, 2, 11));
        answer("""
                {"reply": "Navrhuji tofu.",
                 "actions": [{"type": "ADD_MEAL", "foodQueryEn": "tofu", "amountGrams": 100}]}""");

        ChatResponse response = chat("Přidej tofu");

        assertEquals("1", response.proposal().get(0).action().foodCode());
    }

    @Test
    void doesNotSearchTwiceWhenTheTwoNamesAreTheSame() {
        when(profileService.get(USER)).thenReturn(profile());
        when(foodService.search(eq("quinoa"), any(), eq(0), eq(5))).thenReturn(hitsNamed("1", "Bio zrno"));
        when(foodService.get("1")).thenReturn(food("1", "Bio zrno", 120, 4.4, 21.3, 1.9));
        answer("""
                {"reply": "Navrhuji quinou.",
                 "actions": [{"type": "ADD_MEAL", "foodQuery": "quinoa", "foodQueryEn": "Quinoa", "amountGrams": 150}]}""");

        ChatResponse response = chat("Přidej quinou");

        assertEquals("1", response.proposal().get(0).action().foodCode());
        verify(foodService, times(1)).search(any(), any(), anyInt(), anyInt());
    }

    @Test
    void skipsFoodsWhoseNutritionValuesCannotBeReal() {
        when(profileService.get(USER)).thenReturn(profile());
        when(foodService.search(eq("rýže"), any(), eq(0), eq(5)))
                .thenReturn(hitsNamed("1", "Rýže kJ", "2", "Rýže bez energie", "3", "Rýže moc", "4", "Rýže"));
        // kilojoules in the kcal field
        when(foodService.get("1")).thenReturn(food("1", "Rýže kJ", 1500, 7, 78, 0.6));
        // energy missing
        when(foodService.get("2")).thenReturn(food("2", "Rýže bez energie", 0, 7, 78, 0.6));
        // more than 100 g in 100 g
        when(foodService.get("3")).thenReturn(food("3", "Rýže moc", 800, 70, 80, 10));
        when(foodService.get("4")).thenReturn(food("4", "Rýže", 360, 7, 78, 0.6));
        answer("""
                {"reply": "Navrhuji rýži.",
                 "actions": [{"type": "ADD_MEAL", "foodQuery": "rýže", "amountGrams": 100}]}""");

        ChatResponse response = chat("Přidej rýži");

        assertEquals("4", response.proposal().get(0).action().foodCode());
    }

    @Test
    void saysSoWhenEveryFoundFoodHasValuesThatCannotBeReal() {
        when(profileService.get(USER)).thenReturn(profile());
        when(foodService.search(eq("rýže"), any(), eq(0), eq(5))).thenReturn(hitsNamed("1", "Rýže kJ"));
        when(foodService.get("1")).thenReturn(food("1", "Rýže kJ", 1500, 7, 78, 0.6));
        answer("""
                {"reply": "Navrhuji rýži.",
                 "actions": [{"type": "ADD_MEAL", "foodQuery": "rýže", "amountGrams": 100}]}""");

        ChatResponse response = chat("Přidej rýži");

        assertTrue(response.proposal().isEmpty());
        assertTrue(response.reply().contains("Potravinu „rýže“ jsem v databázi nenašel."), response.reply());
    }

    @Test
    void replaceKeepsTheAmountOfTheMealAsItIsEvenWhenThePlanEditingAllowedMoreThanTheAssistantDoes() {
        when(mealService.forDate(USER, DATE)).thenReturn(List.of(meal(34, MealType.DINNER, "Zelenina", 2000)));
        when(profileService.get(USER)).thenReturn(profile());
        when(foodService.search(eq("okurka"), any(), eq(0), eq(5))).thenReturn(hitsNamed("1", "Okurka"));
        when(foodService.get("1")).thenReturn(food("1", "Okurka", 15, 0.7, 3.6, 0.1));
        answer("""
                {"reply": "Navrhuji okurku.",
                 "actions": [{"type": "REPLACE_MEAL", "mealId": 34, "newFoodQuery": "okurka"}]}""");

        ChatResponse response = chat("Nahraď zeleninu okurkou");

        // 2000 g is the user's own amount, not a value of the model.
        assertEquals(0, BigDecimal.valueOf(2000).compareTo(response.proposal().get(0).action().amountGrams()));
    }

    @Test
    void replaceJudgesAnAmountThatTheModelGives() {
        when(mealService.forDate(USER, DATE)).thenReturn(List.of(meal(34, MealType.DINNER, "Zelenina", 200)));
        answer("""
                {"reply": "Navrhuji okurku.",
                 "actions": [{"type": "REPLACE_MEAL", "mealId": 34, "newFoodQuery": "okurka", "amountGrams": 3}]}""");

        ChatResponse response = chat("Nahraď zeleninu okurkou");

        assertTrue(response.proposal().isEmpty());
        assertTrue(response.reply().contains("Množství jídla (3 g) je mimo rozumný rozsah 5–1500 g."), response.reply());
    }

    // ---- the answer of the model

    @Test
    void anAnswerThatIsNotJsonGivesAnApologyAndNoProposal() {
        answer("Sorry, I cannot do that {");

        ChatResponse response = chat("Cokoli");

        assertEquals(AiAssistantService.BROKEN_ANSWER, response.reply());
        assertTrue(response.proposal().isEmpty());
    }

    @Test
    void anUnknownKindOfChangeIsReportedNotIgnored() {
        answer("""
                {"reply": "Navrhuji formát disku.",
                 "actions": [{"type": "FORMAT_DISK"}]}""");

        ChatResponse response = chat("Cokoli");

        assertTrue(response.proposal().isEmpty());
        assertTrue(response.reply().startsWith("Navrhuji formát disku."));
        assertTrue(response.reply().contains("Upozornění: Asistent navrhl změnu, kterou neumím provést."));
    }

    @Test
    void anAnswerWithoutChangesIsJustTheReply() {
        answer("""
                {"reply": "Bílkoviny jsou důležité.", "actions": []}""");

        ChatResponse response = chat("K čemu jsou bílkoviny?");

        assertEquals("Bílkoviny jsou důležité.", response.reply());
        assertTrue(response.proposal().isEmpty());
    }

    @Test
    void aMissingReplyGetsAShortOne() {
        answer("""
                {"actions": []}""");

        assertEquals("Rozumím.", chat("Ahoj").reply());
    }

    @Test
    void proposesAtMostTenChangesAndSaysSo() {
        plan(day(10, 1, "Push", false));
        String delete = "{\"type\": \"DELETE_WORKOUT\", \"dayId\": 10}";
        answer("{\"reply\": \"Navrhuji hodně.\", \"actions\": [" + String.join(",", Collections.nCopies(12, delete)) + "]}");

        ChatResponse response = chat("Smaž všechno");

        assertEquals(AiDtos.MAX_ACTIONS, response.proposal().size());
        assertTrue(response.reply().contains("příliš mnoho změn"));
    }

    @Test
    void numbersWrittenAsStringsAreUnderstood() {
        plan(day(10, 1, "Push", false));
        answer("""
                {"reply": "Navrhuji přesun.",
                 "actions": [{"type": "MOVE_WORKOUT", "dayId": "10", "targetWeekday": "5"}]}""");

        ChatResponse response = chat("Přesuň push na pátek");

        assertEquals(10L, response.proposal().get(0).action().dayId());
        assertEquals(5, response.proposal().get(0).action().targetWeekday());
    }

    @Test
    void aCodeFenceAroundTheJsonIsRemoved() {
        Map<String, Object> parsed = AiAssistantService.parse("```json\n{\"reply\": \"Ahoj\"}\n```");

        assertNotNull(parsed);
        assertEquals("Ahoj", parsed.get("reply"));
        assertNull(AiAssistantService.parse("[1, 2]"));
    }

    @Test
    void aFailureOfTheModelCallReachesTheCaller() {
        when(gemini.completeJson(any(), anyList())).thenThrow(new ApiException(HttpStatus.BAD_GATEWAY, GeminiClient.UNAVAILABLE));

        ApiException ex = assertThrows(ApiException.class, () -> chat("Ahoj"));

        assertEquals(GeminiClient.UNAVAILABLE, ex.getMessage());
    }

    // ---- history and status

    @Test
    void passesTheLastMessagesToTheModelAsAConversationThatStartsWithTheUser() {
        List<HistoryMessage> history = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            history.add(new HistoryMessage("assistant", "a" + i));
            history.add(new HistoryMessage("user", "u" + i));
        }
        answer("""
                {"reply": "Ok", "actions": []}""");

        service.chat(USER, new ChatRequest("nová", DATE, history));

        verify(gemini).completeJson(eq("prompt"), turns.capture());
        // The last eight are a1 u1 a2 u2 a3 u3 a4 u4; a1 is dropped (the model needs the user first) and u4, which
        // ends the history, is joined with the new message.
        List<Turn> sent = turns.getValue();
        assertEquals(List.of("user", "model", "user", "model", "user", "model", "user"),
                sent.stream().map(Turn::role).toList());
        assertEquals("u1", sent.get(0).text());
        assertEquals("u4\n\nnová", sent.get(6).text());
    }

    @Test
    void aConversationWithoutHistoryIsJustTheMessage() {
        answer("""
                {"reply": "Ok", "actions": []}""");

        chat("Ahoj");

        verify(gemini).completeJson(eq("prompt"), turns.capture());
        assertEquals(List.of(new Turn("user", "Ahoj")), turns.getValue());
    }

    @Test
    void cutsVeryLongMessagesOfTheHistory() {
        List<Turn> sent = AiAssistantService.turns(
                List.of(new HistoryMessage("user", "x".repeat(4000)), new HistoryMessage("assistant", "ok")), "dál");

        assertEquals(AiAssistantService.HISTORY_MESSAGE_CHARS + 1, sent.get(0).text().length());
        assertEquals("model", sent.get(1).role());
        assertEquals("user", sent.get(2).role());
    }

    @Test
    void statusFollowsTheKeyOfTheModel() {
        when(gemini.isConfigured()).thenReturn(false, true);

        assertFalse(service.status().configured());
        assertTrue(service.status().configured());
    }

    // ---- fixtures

    private ChatResponse chat(String message) {
        return service.chat(USER, new ChatRequest(message, DATE, null));
    }

    private void answer(String json) {
        when(gemini.completeJson(any(), anyList())).thenReturn(json);
    }

    private void plan(DayResponse... days) {
        when(trainingPlanService.current(USER)).thenReturn(
                new PlanResponse(1, null, null, null, null, null, null, null, null, List.of(days)));
    }

    private static DayResponse day(long id, int weekday, String title, boolean locked, ExerciseItem... exercises) {
        return new DayResponse(id, (int) id, weekday, null, title, null, 45, locked, List.of(exercises));
    }

    private static ExerciseItem item(long id, String name, ExerciseRole role, int sets, Integer repsMin,
                                     Integer repsMax, int rest, Integer seconds) {
        return new ExerciseItem(id, (int) id, name, List.of(), role, sets, repsMin, repsMax, rest, seconds);
    }

    private static ExerciseSummary summary(int id, String name) {
        return new ExerciseSummary(id, name, null, List.of(), List.of(), List.of());
    }

    private static ProfileResponse profile(String... allergies) {
        return new ProfileResponse(
                new Personal("Jan", "Novák", "jan@example.test", null, null, null, null),
                new Goals(Goal.MAINTENANCE, null, null, null, null, Set.of(), false),
                new Diet("Bez omezení", 4, List.of(allergies), List.of(), List.of()));
    }

    private static FoodSearchResponse hits(String... codes) {
        List<FoodSearchResult> items = new ArrayList<>();
        for (String code : codes) {
            items.add(new FoodSearchResult(code, "Potravina " + code, null, null));
        }
        return new FoodSearchResponse(items, 0, 5, items.size());
    }

    /** Hits with a name each: code, name, code, name... */
    private static FoodSearchResponse hitsNamed(String... codesAndNames) {
        List<FoodSearchResult> items = new ArrayList<>();
        for (int i = 0; i < codesAndNames.length; i += 2) {
            items.add(new FoodSearchResult(codesAndNames[i], codesAndNames[i + 1], null, null));
        }
        return new FoodSearchResponse(items, 0, 5, items.size());
    }

    private static FoodDto food(String code, String name, double kcalPer100g) {
        return food(code, name, kcalPer100g, 20, 0, 10);
    }

    private static FoodDto food(String code, String name, double kcalPer100g, double protein, double carbs, double fat) {
        return new FoodDto(code, name, null, null, kcalPer100g, protein, carbs, fat, null, null, null, null, List.of());
    }

    private static MealResponse meal(long id, MealType type, String name, int grams) {
        LocalTime time = type == MealType.DINNER ? LocalTime.of(19, 0) : LocalTime.of(10, 30);
        return new MealResponse(id, DATE, type, time, "1", name, null, BigDecimal.valueOf(grams), 330, 30, 0, 10);
    }
}
