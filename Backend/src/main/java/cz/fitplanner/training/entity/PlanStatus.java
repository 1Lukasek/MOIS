package cz.fitplanner.training.entity;

/** A user has at most one ACTIVE plan; regenerating archives the previous one. */
public enum PlanStatus {
    ACTIVE, ARCHIVED
}
