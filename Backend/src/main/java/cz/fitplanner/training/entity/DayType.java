package cz.fitplanner.training.entity;

/** Kind of training day. title = Czech name shown to the user. */
public enum DayType {
    CHEST_TRICEPS("Hrudník & triceps"),
    BACK_BICEPS("Záda & biceps"),
    LEGS_CORE("Nohy & core"),
    SHOULDERS_ARMS("Ramena & ruce"),
    FULL_BODY_A("Celé tělo A"),
    FULL_BODY_B("Celé tělo B"),
    UPPER("Horní polovina"),
    LOWER("Dolní polovina"),
    CARDIO("Kardio");

    private final String title;

    DayType(String title) {
        this.title = title;
    }

    public String title() {
        return title;
    }
}
