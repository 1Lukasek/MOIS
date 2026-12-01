package cz.fitplanner.training.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A plan exercise ticked off on a day. Plain ids without FKs, like the rest of the module: plans, workouts and
 * exercises are never erased, so these rows stay valid for statistics. Unticking deletes the row.
 */
@Entity
@Table(name = "exercise_completion",
        uniqueConstraints = @UniqueConstraint(name = "uk_completion_exercise_day",
                columnNames = {"plan_exercise_id", "done_on"}),
        indexes = @Index(name = "idx_completion_user_day", columnList = "user_id, done_on"))
@Getter
@Setter
@NoArgsConstructor
public class ExerciseCompletion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Account id (users.id), no entity link to the auth module. */
    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false)
    private Long planExerciseId;

    @Column(nullable = false)
    private LocalDate doneOn;

    @Column(nullable = false)
    private Instant completedAt = Instant.now();
}
