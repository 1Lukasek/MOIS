package cz.fitplanner.nutrition.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cz.fitplanner.profile.entity.Gender;
import cz.fitplanner.profile.entity.Goal;
import org.junit.jupiter.api.Test;

class TargetCalculatorTest {

    @Test
    void otherGenderUsesNeutralMifflinOffsetAndCalorieFloor() {
        var target = TargetCalculator.calculate(Gender.OTHER, 30, 184, 82.4, Goal.MAINTENANCE, 4);
        var lowTarget = TargetCalculator.calculate(Gender.OTHER, 100, 100, 30, Goal.WEIGHT_LOSS, 1);

        assertEquals(2440, target.kcal());
        assertEquals(1350, lowTarget.kcal());
    }
}
