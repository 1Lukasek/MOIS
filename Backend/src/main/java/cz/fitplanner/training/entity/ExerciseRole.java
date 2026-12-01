package cz.fitplanner.training.entity;

/**
 * How an exercise is prescribed. MAIN: heavy compound lift, never dropped to fit the time.
 * ACCESSORY: sets x reps. TIMED: sets x seconds (plank). CARDIO: one continuous block of minutes.
 */
public enum ExerciseRole {
    MAIN, ACCESSORY, TIMED, CARDIO
}
