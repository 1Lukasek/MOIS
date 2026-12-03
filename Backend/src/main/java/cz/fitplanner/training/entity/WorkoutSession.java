package cz.fitplanner.training.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

/**
 * A workout as it was done on a day: the exercises of the plan workout, copied when the first one was ticked off,
 * and which of them have been ticked. It lives apart from the plan, so changing, replacing or deleting the plan never
 * alters what was done. Plain ids without FKs, like the rest of the module. One per user and day; it exists while at
 * least one exercise is ticked, taking back the last tick removes it.
 */
@Entity
@Table(name = "workout_session",
        uniqueConstraints = @UniqueConstraint(name = "uk_session_user_day", columnNames = {"user_id", "done_on"}))
@Getter
@Setter
@NoArgsConstructor
public class WorkoutSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Account id (users.id), no entity link to the auth module. */
    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false)
    private LocalDate doneOn;

    /** The plan workout it was copied from. The plan may have been changed or replaced since. */
    private Long planDayId;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    @OneToMany(mappedBy = "session", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder")
    @BatchSize(size = 50)
    private List<SessionExercise> exercises = new ArrayList<>();

    public boolean anyDone() {
        return exercises.stream().anyMatch(e -> e.getDoneAt() != null);
    }

    /** Every exercise ticked off (a workout without exercises is never done). */
    public boolean allDone() {
        return !exercises.isEmpty() && exercises.stream().allMatch(e -> e.getDoneAt() != null);
    }

    /** Reps times weight over all the logged sets of the workout. */
    public double volumeKg() {
        return exercises.stream().mapToDouble(SessionExercise::volumeKg).sum();
    }
}
