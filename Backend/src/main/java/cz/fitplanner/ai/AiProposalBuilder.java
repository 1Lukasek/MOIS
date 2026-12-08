package cz.fitplanner.ai;

import cz.fitplanner.ai.AiDtos.ActionType;
import cz.fitplanner.ai.AiDtos.AiAction;
import cz.fitplanner.ai.AiDtos.ProposedAction;
import cz.fitplanner.common.ApiException;
import cz.fitplanner.exercises.dto.ExerciseDtos.ExerciseSummary;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.foods.dto.FoodDto;
import cz.fitplanner.foods.dto.FoodSearchResponse.FoodSearchResult;
import cz.fitplanner.foods.service.FoodService;
import cz.fitplanner.meals.dto.MealDtos.MealResponse;
import cz.fitplanner.meals.entity.MealType;
import cz.fitplanner.meals.service.MealNutrition;
import cz.fitplanner.meals.service.MealService;
import cz.fitplanner.profile.service.ProfileService;
import cz.fitplanner.training.dto.TrainingDtos.DayResponse;
import cz.fitplanner.training.dto.TrainingDtos.ExerciseItem;
import cz.fitplanner.training.dto.TrainingDtos.ExerciseKind;
import cz.fitplanner.training.dto.TrainingDtos.PlanResponse;
import cz.fitplanner.training.dto.TrainingDtos.Prescription;
import cz.fitplanner.training.entity.ExerciseRole;
import cz.fitplanner.training.service.TrainingPlanService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Turns the actions the model suggested into a proposal the user can read and confirm: every reference is checked
 * against the real plan and meals, foods are looked up and chosen here (so the user sees which one), and every change
 * gets a one-line summary. Nothing is changed. A suggestion that can't be carried out becomes a problem to tell the user
 * about instead. Only calls that read, or that store a food in the local catalog, are made.
 */
@Component
@RequiredArgsConstructor
@Slf4j
class AiProposalBuilder {

    private static final String[] WEEKDAYS = {"pondělí", "úterý", "středa", "čtvrtek", "pátek", "sobota", "neděle"};
    private static final BigDecimal DEFAULT_GRAMS = BigDecimal.valueOf(150);
    private static final int FOOD_CANDIDATES = 5;
    /** What a new exercise is compared with when the model's values are checked: it has none yet. */
    private static final Prescription NOTHING_YET = new Prescription(null, null, null, null, null);

    private final TrainingPlanService trainingPlanService;
    private final MealService mealService;
    private final FoodService foodService;
    private final ProfileService profileService;
    private final ExerciseService exerciseService;
    private final Validator validator;

    /** The changes that can be made, and what is wrong with the others. */
    record Result(List<ProposedAction> items, List<String> problems) {
    }

    /** rawActions is the "actions" value of the model's answer. */
    Result build(long userId, LocalDate selectedDate, Object rawActions) {
        Run run = new Run(userId, selectedDate);
        List<ProposedAction> items = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        if (rawActions instanceof List<?> list) {
            if (list.size() > AiDtos.MAX_ACTIONS) {
                problems.add("Asistent navrhl příliš mnoho změn najednou, ukazuji prvních " + AiDtos.MAX_ACTIONS + ".");
            }
            for (Object raw : list.stream().limit(AiDtos.MAX_ACTIONS).toList()) {
                if (!(raw instanceof Map<?, ?> map)) {
                    continue;
                }
                try {
                    items.add(propose(run, map));
                } catch (ApiException ex) {
                    problems.add(ex.getMessage());
                } catch (RuntimeException ex) {
                    log.warn("A change suggested by the assistant could not be prepared", ex);
                    problems.add("Jednu z navržených změn se nepodařilo připravit.");
                }
            }
        }
        return new Result(List.copyOf(items), List.copyOf(problems));
    }

    static ExerciseKind kindOf(ExerciseRole role) {
        return switch (role) {
            case MAIN, ACCESSORY -> ExerciseKind.REPS;
            case TIMED -> ExerciseKind.TIMED;
            case CARDIO -> ExerciseKind.CARDIO;
        };
    }

    private ProposedAction propose(Run run, Map<?, ?> raw) {
        ActionType type = enumValue(ActionType.class, raw.get("type"));
        if (type == null) {
            throw problem("Asistent navrhl změnu, kterou neumím provést.");
        }
        ProposedAction proposed = switch (type) {
            case MOVE_WORKOUT -> moveWorkout(run, raw);
            case ADD_WORKOUT -> addWorkout(run, raw);
            case DELETE_WORKOUT -> deleteWorkout(run, raw);
            case ADD_EXERCISE -> addExercise(run, raw);
            case UPDATE_EXERCISE -> updateExercise(run, raw);
            case REMOVE_EXERCISE -> removeExercise(run, raw);
            case ADD_MEAL -> addMeal(run, raw);
            case REPLACE_MEAL -> replaceMeal(run, raw);
            case REMOVE_MEAL -> removeMeal(run, raw);
        };
        // The same rules /apply checks: what is proposed here can always be confirmed.
        Set<ConstraintViolation<AiAction>> violations = validator.validate(proposed.action());
        if (!violations.isEmpty()) {
            throw problem(violations.iterator().next().getMessage());
        }
        return proposed;
    }

    // ---- workouts

    private ProposedAction moveWorkout(Run run, Map<?, ?> raw) {
        DayResponse day = editableDay(run, raw);
        int target = weekday(raw.get("targetWeekday"));
        String title = text(raw.get("title"));
        String newTitle = title == null ? day.title() : title;
        boolean renamed = !newTitle.equals(day.title());
        if (day.weekday() == target && !renamed) {
            throw problem("Trénink „" + day.title() + "“ už v tento den je.");
        }

        String summary;
        if (day.weekday() == target) {
            summary = "Přejmenovat trénink „" + day.title() + "“ na „" + newTitle + "“";
        } else {
            summary = "Přesunout trénink „" + day.title() + "“: " + WEEKDAYS[day.weekday() - 1] + " → " + WEEKDAYS[target - 1];
            if (renamed) {
                summary += ", nový název „" + newTitle + "“";
            }
        }
        DayResponse other = run.plan().days().stream()
                .filter(d -> d.weekday() == target && d.id() != day.id()).findFirst().orElse(null);
        if (other != null) {
            requireUnlocked(other);
            if (AiActionExecutor.freeWeekday(run.plan().days()) < 0) {
                throw problem("Všechny dny v týdnu jsou obsazené, tréninky nelze prohodit.");
            }
            summary += "; trénink „" + other.title() + "“ se prohodí na " + WEEKDAYS[day.weekday() - 1];
        }
        return new ProposedAction(AiAction.builder().type(ActionType.MOVE_WORKOUT).dayId(day.id())
                .targetWeekday(target).title(newTitle).build(), summary);
    }

    private ProposedAction addWorkout(Run run, Map<?, ?> raw) {
        int weekday = weekday(raw.get("weekday"));
        String title = text(raw.get("title"));
        if (title == null) {
            throw problem("Chybí název nového tréninku.");
        }
        String focus = text(raw.get("focus"));
        if (run.plan().days().stream().anyMatch(d -> d.weekday() == weekday)) {
            throw problem("V den „" + WEEKDAYS[weekday - 1] + "“ už trénink máte.");
        }
        String summary = "Přidat trénink „" + title + "“ (" + WEEKDAYS[weekday - 1] + ")"
                + (focus == null ? "" : ", zaměření: " + focus);
        return new ProposedAction(AiAction.builder().type(ActionType.ADD_WORKOUT).weekday(weekday).title(title)
                .focus(focus).build(), summary);
    }

    private ProposedAction deleteWorkout(Run run, Map<?, ?> raw) {
        DayResponse day = editableDay(run, raw);
        String summary = "Smazat trénink „" + day.title() + "“ (" + WEEKDAYS[day.weekday() - 1] + ", cviků: "
                + day.exercises().size() + ")";
        return new ProposedAction(AiAction.builder().type(ActionType.DELETE_WORKOUT).dayId(day.id()).build(), summary);
    }

    private ProposedAction addExercise(Run run, Map<?, ?> raw) {
        DayResponse day = editableDay(run, raw);
        Integer exerciseId = intValue(raw.get("exerciseId"));
        if (exerciseId == null) {
            throw problem("Návrh cviku je neúplný (chybí exerciseId).");
        }
        ExerciseSummary exercise = exerciseService.summaries(List.of(exerciseId)).get(exerciseId);
        if (exercise == null) {
            throw problem("Cvik, který asistent navrhl, v katalogu neexistuje.");
        }
        ExerciseKind kind = enumValue(ExerciseKind.class, raw.get("kind"));
        if (kind == null) {
            kind = ExerciseKind.REPS;
        }
        Prescription prescription = switch (kind) {
            case REPS -> new Prescription(intOr(raw, "sets", 3), intOr(raw, "repsMin", 8), intOr(raw, "repsMax", 12),
                    intOr(raw, "restSeconds", 60), null);
            case TIMED -> new Prescription(intOr(raw, "sets", 3), null, null, intOr(raw, "restSeconds", 45),
                    intOr(raw, "durationSeconds", 45));
            case CARDIO -> new Prescription(1, null, null, 0, intOr(raw, "durationSeconds", 600));
        };
        checkPrescription(kind, prescription, NOTHING_YET);
        String summary = "Přidat do tréninku „" + day.title() + "“ cvik „" + exercise.name() + "“: "
                + describe(kind, prescription);
        return new ProposedAction(AiAction.builder().type(ActionType.ADD_EXERCISE).dayId(day.id())
                .exerciseId(exerciseId).kind(kind).prescription(prescription).build(), summary);
    }

    private ProposedAction updateExercise(Run run, Map<?, ?> raw) {
        DayResponse day = editableDay(run, raw);
        ExerciseItem item = item(day, raw);
        ExerciseKind kind = kindOf(item.role());
        Prescription before = prescriptionOf(item, kind);
        // Only what the model changes: the rest stays as it is in the plan.
        Prescription after = switch (kind) {
            case REPS -> new Prescription(intOr(raw, "sets", item.sets()), intOr(raw, "repsMin", item.repsMin()),
                    intOr(raw, "repsMax", item.repsMax()), intOr(raw, "restSeconds", item.restSeconds()), null);
            case TIMED -> new Prescription(intOr(raw, "sets", item.sets()), null, null,
                    intOr(raw, "restSeconds", item.restSeconds()), intOr(raw, "durationSeconds", item.durationSeconds()));
            case CARDIO -> new Prescription(1, null, null, 0, intOr(raw, "durationSeconds", item.durationSeconds()));
        };
        if (after.equals(before)) {
            throw problem("Cvik „" + item.name() + "“ už je tak nastavený.");
        }
        checkPrescription(kind, after, before);
        String summary = "Upravit cvik „" + item.name() + "“ v tréninku „" + day.title() + "“: "
                + describe(kind, before) + " → " + describe(kind, after);
        return new ProposedAction(AiAction.builder().type(ActionType.UPDATE_EXERCISE).dayId(day.id())
                .itemId(item.id()).prescription(after).build(), summary);
    }

    private ProposedAction removeExercise(Run run, Map<?, ?> raw) {
        DayResponse day = editableDay(run, raw);
        ExerciseItem item = item(day, raw);
        String summary = "Odebrat cvik „" + item.name() + "“ z tréninku „" + day.title() + "“";
        return new ProposedAction(AiAction.builder().type(ActionType.REMOVE_EXERCISE).dayId(day.id())
                .itemId(item.id()).build(), summary);
    }

    // ---- meals

    private ProposedAction addMeal(Run run, Map<?, ?> raw) {
        BigDecimal grams = grams(raw.get("amountGrams"), DEFAULT_GRAMS);
        FoodDto food = food(run, text(raw.get("foodQuery")), text(raw.get("foodQueryEn")), "Chybí název potraviny.");
        checkPortion(food, grams);
        LocalDate date = dateOr(raw.get("date"), run.selectedDate);
        MealType type = enumValue(MealType.class, raw.get("mealType"));
        if (type == null) {
            type = MealType.LUNCH;
        }
        LocalTime time = timeOr(raw.get("time"), defaultTimeFor(type));
        String summary = "Přidat " + toMeal(type) + " (" + shortDate(date) + ", " + time + "): " + food.name() + ", "
                + gramsText(grams) + ", " + kcal(food, grams) + " kcal";
        return new ProposedAction(AiAction.builder().type(ActionType.ADD_MEAL).date(date).mealType(type).time(time)
                .foodCode(food.code()).amountGrams(grams).build(), summary);
    }

    private ProposedAction replaceMeal(Run run, Map<?, ?> raw) {
        LocalDate date = dateOr(raw.get("date"), run.selectedDate);
        MealResponse existing = meal(run, date, raw);
        BigDecimal grams = grams(raw.get("amountGrams"), existing.amountGrams());
        FoodDto food = food(run, firstText(raw, "newFoodQuery", "foodQuery"), firstText(raw, "newFoodQueryEn", "foodQueryEn"),
                "Chybí náhrada potraviny.");
        checkPortion(food, grams);
        String summary = "Nahradit „" + existing.foodName() + "“ (" + gramsText(existing.amountGrams()) + ", "
                + toMeal(existing.mealType()) + ") za „" + food.name() + "“: " + gramsText(grams) + ", "
                + kcal(food, grams) + " kcal";
        // The new meal takes the place of the old one: same day, type and time.
        return new ProposedAction(AiAction.builder().type(ActionType.REPLACE_MEAL).mealId(existing.id())
                .date(existing.date()).mealType(existing.mealType()).time(existing.time()).foodCode(food.code())
                .amountGrams(grams).build(), summary);
    }

    private ProposedAction removeMeal(Run run, Map<?, ?> raw) {
        LocalDate date = dateOr(raw.get("date"), run.selectedDate);
        MealResponse existing = meal(run, date, raw);
        String summary = "Odebrat z jídelníčku: " + existing.foodName() + ", " + gramsText(existing.amountGrams())
                + " (" + toMeal(existing.mealType()) + ", " + shortDate(existing.date()) + ")";
        return new ProposedAction(AiAction.builder().type(ActionType.REMOVE_MEAL).mealId(existing.id())
                .date(existing.date()).build(), summary);
    }

    /**
     * The food of a meal, chosen here so the user sees which one, and stored locally so /apply needs no network. The
     * Czech name goes first and the hit has to carry it in its name (the curated basic foods come first in the search,
     * while Open Food Facts answers "kuřecí prso" with ham as well). Without such a hit the first food that has real
     * nutrition values is taken, from the English name when there is one.
     */
    private FoodDto food(Run run, String czech, String english, String missing) {
        if (czech == null && english == null) {
            throw problem(missing);
        }
        List<FoodSearchResult> hits = czech == null ? List.of() : search(run, czech);
        for (FoodSearchResult hit : hits) {
            FoodDto food = named(hit, czech) ? usable(hit) : null;
            if (food != null) {
                return food;
            }
        }
        if (english != null && !english.equalsIgnoreCase(czech)) {
            hits = search(run, english);
        }
        for (FoodSearchResult hit : hits) {
            FoodDto food = usable(hit);
            if (food != null) {
                return food;
            }
        }
        throw problem("Potravinu „" + (czech != null ? czech : english) + "“ jsem v databázi nenašel.");
    }

    private List<FoodSearchResult> search(Run run, String query) {
        return foodService.search(query, run.allergies(), 0, FOOD_CANDIDATES).items();
    }

    /** The food of the hit when it has complete and believable nutrition values, otherwise null. */
    private FoodDto usable(FoodSearchResult hit) {
        try {
            FoodDto food = foodService.get(hit.code());
            if (AiLimits.plausible(food)) {
                return food;
            }
            log.debug("Food {} skipped: nutrition values that can't be real", hit.code());
        } catch (ApiException ex) {
            log.debug("Food {} skipped: {}", hit.code(), ex.getMessage());
        }
        return null;
    }

    private static boolean named(FoodSearchResult hit, String name) {
        return plain(hit.name()).contains(plain(name));
    }

    /** Lower case without diacritics, so "Rýže" and "ryze" are the same. */
    private static String plain(String text) {
        return text == null ? "" : Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
    }

    /** The first of the keys the model gave a text for. */
    private static String firstText(Map<?, ?> raw, String... keys) {
        for (String key : keys) {
            String text = text(raw.get(key));
            if (text != null) {
                return text;
            }
        }
        return null;
    }

    /** A portion is the amount of one food: what has more energy than that is a mistake, not a big meal. */
    private static void checkPortion(FoodDto food, BigDecimal grams) {
        int kcal = kcal(food, grams);
        if (kcal > AiLimits.PORTION_KCAL_MAX) {
            throw problem("„" + food.name() + "“ v množství " + gramsText(grams) + " má " + kcal
                    + " kcal, to je na jednu položku příliš (nejvýše " + AiLimits.PORTION_KCAL_MAX + " kcal).");
        }
    }

    private static MealResponse meal(Run run, LocalDate date, Map<?, ?> raw) {
        long id = id(raw, "mealId");
        return run.meals(date).stream().filter(m -> m.id() == id).findFirst()
                .orElseThrow(() -> problem("Jídlo, které asistent navrhl změnit, v jídelníčku na " + shortDate(date)
                        + " není."));
    }

    private static int kcal(FoodDto food, BigDecimal grams) {
        return (int) Math.round(MealNutrition.forPortion(food.kcal(), grams));
    }

    // ---- plan lookups

    private static DayResponse editableDay(Run run, Map<?, ?> raw) {
        long id = id(raw, "dayId");
        DayResponse day = run.plan().days().stream().filter(d -> d.id() == id).findFirst()
                .orElseThrow(() -> problem("Trénink, který asistent navrhl změnit, v plánu není."));
        requireUnlocked(day);
        return day;
    }

    private static void requireUnlocked(DayResponse day) {
        if (day.locked()) {
            throw problem("Trénink „" + day.title() + "“ je dnes zamčený, protože už je rozcvičený. "
                    + "Odemkněte ho odebráním odškrtnutí, nebo počkejte do zítřka.");
        }
    }

    private static ExerciseItem item(DayResponse day, Map<?, ?> raw) {
        long id = id(raw, "itemId");
        return day.exercises().stream().filter(e -> e.id() == id).findFirst()
                .orElseThrow(() -> problem("Cvik, který asistent navrhl změnit, v tréninku „" + day.title() + "“ není."));
    }

    private static Prescription prescriptionOf(ExerciseItem item, ExerciseKind kind) {
        return switch (kind) {
            case REPS -> new Prescription(item.sets(), item.repsMin(), item.repsMax(), item.restSeconds(), null);
            case TIMED -> new Prescription(item.sets(), null, null, item.restSeconds(), item.durationSeconds());
            case CARDIO -> new Prescription(1, null, null, 0, item.durationSeconds());
        };
    }

    /**
     * The rules of the plan editing the Bean Validation annotations can't say, and sensible values (a pause of 2
     * seconds is minutes taken for seconds). Only what the model changes is judged: what it leaves as it is in the plan
     * is not its doing, and the plan editing itself allows wider values.
     */
    private static void checkPrescription(ExerciseKind kind, Prescription p, Prescription before) {
        if (kind == ExerciseKind.REPS && p.repsMax() < p.repsMin()) {
            throw problem("Maximum opakování nesmí být menší než minimum.");
        }
        if (kind == ExerciseKind.CARDIO && p.durationSeconds() < 60) {
            throw problem("Kardio musí trvat alespoň minutu.");
        }
        if (kind == ExerciseKind.REPS && !Objects.equals(p.repsMax(), before.repsMax())
                && p.repsMax() > AiLimits.REPS_MAX) {
            throw problem("Opakování (" + p.repsMax() + ") jsou mimo rozumný rozsah 1–" + AiLimits.REPS_MAX + ".");
        }
        if (kind != ExerciseKind.CARDIO && !Objects.equals(p.restSeconds(), before.restSeconds())
                && (p.restSeconds() < AiLimits.REST_MIN || p.restSeconds() > AiLimits.REST_MAX)) {
            throw problem("Pauza (" + p.restSeconds() + " s) je mimo rozumný rozsah " + AiLimits.REST_MIN + "–"
                    + AiLimits.REST_MAX + " s.");
        }
        if (kind == ExerciseKind.TIMED && !Objects.equals(p.durationSeconds(), before.durationSeconds())
                && (p.durationSeconds() < AiLimits.HOLD_MIN || p.durationSeconds() > AiLimits.HOLD_MAX)) {
            throw problem("Délka cviku (" + duration(p.durationSeconds()) + ") je mimo rozumný rozsah "
                    + AiLimits.HOLD_MIN + "–" + AiLimits.HOLD_MAX + " s.");
        }
        if (kind == ExerciseKind.CARDIO && !Objects.equals(p.durationSeconds(), before.durationSeconds())
                && (p.durationSeconds() < AiLimits.CARDIO_MIN || p.durationSeconds() > AiLimits.CARDIO_MAX)) {
            throw problem("Délka kardia (" + duration(p.durationSeconds()) + ") je mimo rozumný rozsah "
                    + AiLimits.CARDIO_MIN / 60 + "–" + AiLimits.CARDIO_MAX / 60 + " min.");
        }
    }

    private static String describe(ExerciseKind kind, Prescription p) {
        return switch (kind) {
            case REPS -> p.sets() + " × " + p.repsMin() + (p.repsMax().equals(p.repsMin()) ? "" : "–" + p.repsMax())
                    + ", pauza " + p.restSeconds() + " s";
            case TIMED -> p.sets() + " × " + duration(p.durationSeconds()) + ", pauza " + p.restSeconds() + " s";
            case CARDIO -> duration(p.durationSeconds());
        };
    }

    private static String duration(int seconds) {
        if (seconds < 60) {
            return seconds + " s";
        }
        return seconds % 60 == 0 ? seconds / 60 + " min" : seconds / 60 + " min " + seconds % 60 + " s";
    }

    // ---- reading the model's values

    private static int weekday(Object value) {
        Integer weekday = intValue(value);
        if (weekday == null || weekday < 1 || weekday > 7) {
            throw problem("Asistent navrhl neplatný den v týdnu.");
        }
        return weekday;
    }

    /** The amount the model gave, checked; without one the fallback (what the meal has now, or a default) is used as it is. */
    private static BigDecimal grams(Object value, BigDecimal fallback) {
        Number number = number(value);
        if (number == null) {
            return fallback;
        }
        BigDecimal grams = new BigDecimal(number.toString());
        if (grams.compareTo(BigDecimal.valueOf(AiLimits.GRAMS_MIN)) < 0
                || grams.compareTo(BigDecimal.valueOf(AiLimits.GRAMS_MAX)) > 0) {
            throw problem("Množství jídla (" + gramsText(grams) + ") je mimo rozumný rozsah " + AiLimits.GRAMS_MIN
                    + "–" + AiLimits.GRAMS_MAX + " g.");
        }
        return grams;
    }

    private static long id(Map<?, ?> raw, String key) {
        Number number = number(raw.get(key));
        if (number == null) {
            throw problem("Návrh změny je neúplný (chybí " + key + ").");
        }
        return number.longValue();
    }

    private static Integer intValue(Object value) {
        Number number = number(value);
        return number == null ? null : number.intValue();
    }

    private static int intOr(Map<?, ?> raw, String key, Integer fallback) {
        Integer value = intValue(raw.get(key));
        return value != null ? value : fallback;
    }

    /** A number, also when the model wrote it as a string. */
    private static Number number(Object value) {
        if (value instanceof Number number) {
            return number;
        }
        if (value instanceof String string) {
            try {
                return new BigDecimal(string.trim());
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return null;
    }

    private static String text(Object value) {
        if (value == null) {
            return null;
        }
        String text = value.toString().trim();
        return text.isEmpty() ? null : text;
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, Object value) {
        String text = text(value);
        if (text == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, text.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static LocalDate dateOr(Object value, LocalDate fallback) {
        String text = text(value);
        if (text == null) {
            return fallback;
        }
        try {
            return LocalDate.parse(text);
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    private static LocalTime timeOr(Object value, LocalTime fallback) {
        String text = text(value);
        if (text == null) {
            return fallback;
        }
        try {
            return LocalTime.parse(text);
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    private static LocalTime defaultTimeFor(MealType type) {
        return switch (type) {
            case BREAKFAST -> LocalTime.of(8, 0);
            case SNACK -> LocalTime.of(10, 30);
            case LUNCH -> LocalTime.of(13, 0);
            case DINNER -> LocalTime.of(19, 0);
        };
    }

    // ---- wording

    /** "k obědu": the meal in the sentence "Přidat k obědu". */
    private static String toMeal(MealType type) {
        return switch (type) {
            case BREAKFAST -> "ke snídani";
            case SNACK -> "ke svačině";
            case LUNCH -> "k obědu";
            case DINNER -> "k večeři";
        };
    }

    private static String shortDate(LocalDate date) {
        return date.getDayOfMonth() + ". " + date.getMonthValue() + ".";
    }

    private static String gramsText(BigDecimal grams) {
        return grams.stripTrailingZeros().toPlainString() + " g";
    }

    private static ApiException problem(String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, message);
    }

    /** What one assistant answer works with, loaded when first needed. */
    private final class Run {

        private final long userId;
        private final LocalDate selectedDate;
        private PlanResponse plan;
        private boolean planLoaded;
        private Collection<String> allergies;
        private final Map<LocalDate, List<MealResponse>> meals = new HashMap<>();

        private Run(long userId, LocalDate selectedDate) {
            this.userId = userId;
            this.selectedDate = selectedDate;
        }

        PlanResponse plan() {
            if (!planLoaded) {
                planLoaded = true;
                try {
                    plan = trainingPlanService.current(userId);
                } catch (ApiException ex) {
                    plan = null;
                }
            }
            if (plan == null) {
                throw problem("Nemáte tréninkový plán, ve kterém by šlo něco měnit.");
            }
            return plan;
        }

        List<MealResponse> meals(LocalDate date) {
            return meals.computeIfAbsent(date, d -> mealService.forDate(userId, d));
        }

        Collection<String> allergies() {
            if (allergies == null) {
                allergies = profileService.get(userId).diet().allergies();
            }
            return allergies;
        }
    }
}
