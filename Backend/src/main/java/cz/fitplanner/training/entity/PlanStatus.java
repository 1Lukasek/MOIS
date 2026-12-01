package cz.fitplanner.training.entity;

/**
 * A user has one current plan, the ACTIVE one. Every other plan is ARCHIVED: replaced by a new plan (the history,
 * where the plans that were followed can be picked again), saved for later (TrainingPlan.savedAt) or deleted
 * (TrainingPlan.deletedAt). Nothing is ever erased, so that statistics built on the data stay right. There are only
 * two values because ddl-auto=update can't widen the check constraint of a column that exists.
 */
public enum PlanStatus {
    ACTIVE, ARCHIVED
}
