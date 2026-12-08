package cz.fitplanner.ai;

import cz.fitplanner.foods.dto.FoodDto;

/**
 * What the assistant may propose. A value outside these ranges is not a wish but a mistake (a unit mixed up, a food
 * of the wrong kind, bad data): it is told to the user instead of proposed. The instructions for the model are
 * written from the same numbers.
 */
final class AiLimits {

    /** The weight of one food in one meal, in grams. */
    static final int GRAMS_MIN = 5;
    static final int GRAMS_MAX = 1500;
    /** The energy of one portion; more is not one portion of anything. */
    static final int PORTION_KCAL_MAX = 1500;

    /** The plan editing itself allows 1 to 10 sets. */
    static final int SETS_MAX = 10;
    static final int REPS_MAX = 50;
    static final int REST_MIN = 10;
    static final int REST_MAX = 300;
    /** How long a timed exercise (plank) is held, in seconds. */
    static final int HOLD_MIN = 10;
    static final int HOLD_MAX = 300;
    /** How long a cardio block lasts, in seconds. */
    static final int CARDIO_MIN = 5 * 60;
    static final int CARDIO_MAX = 120 * 60;

    private AiLimits() {
    }

    /**
     * Whether nutrition values per 100 g can be real. Open Food Facts has entries with kilojoules in the kcal field,
     * missing energy and the like, and nothing else checks them: the energy must be near what protein, carbs and fat
     * give (4, 4 and 9 kcal per gram) and nothing can weigh more than 100 g per 100 g.
     */
    static boolean plausible(FoodDto food) {
        double kcal = food.kcal();
        double protein = food.proteinG();
        double carbs = food.carbsG();
        double fat = food.fatG();
        if (!within(kcal, 900) || !within(protein, 100) || !within(carbs, 100) || !within(fat, 100)
                || protein + carbs + fat > 105) {
            return false;
        }
        double fromMacros = 4 * protein + 4 * carbs + 9 * fat;
        return Math.abs(kcal - fromMacros) <= Math.max(30, 0.35 * Math.max(kcal, fromMacros));
    }

    private static boolean within(double value, double max) {
        return value >= 0 && value <= max;
    }
}
