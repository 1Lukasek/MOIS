package cz.fitplanner.training.entity;

/**
 * A user has one current plan, the ACTIVE one. ARCHIVED plans were replaced or deleted by the user: they are hidden
 * but stay stored, so that statistics built on them stay right.
 */
public enum PlanStatus {
    ACTIVE, ARCHIVED
}
