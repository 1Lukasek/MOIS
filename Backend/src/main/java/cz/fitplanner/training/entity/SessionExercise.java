package cz.fitplanner.training.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** An exercise of a workout session as it was planned that day, and when it was ticked off. */
@Entity
@Table(name = "session_exercise")
@Getter
@Setter
@NoArgsConstructor
public class SessionExercise {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id")
    private WorkoutSession session;

    /** The plan exercise it was copied from. This is what ticking refers to. */
    @Column(nullable = false)
    private Long planExerciseId;

    private int sortOrder;

    /** Wger exercise id (exercises module). */
    private int exerciseId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private ExerciseRole role;

    private int sets;

    private Integer repsMin;

    private Integer repsMax;

    private int restSeconds;

    private Integer durationSeconds;

    /** Timed exercises: the seconds the plan said then; durationSeconds is what was aimed for that day. */
    private Integer plannedSeconds;

    /** Null while the exercise is not ticked off. */
    private Instant doneAt;

    /** How hard the logged sets or the timed exercise were, null when the user didn't say. */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private Effort effort;

    /** The sets the user logged, reps and weight. Empty while the exercise is only ticked off. */
    @OneToMany(mappedBy = "exercise", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("setNumber")
    @BatchSize(size = 50)
    private List<SessionSet> loggedSets = new ArrayList<>();

    /** Reps times weight over the logged sets; a set without weight adds nothing. */
    public double volumeKg() {
        return loggedSets.stream()
                .filter(s -> s.getWeightKg() != null)
                .mapToDouble(s -> s.getReps() * s.getWeightKg().doubleValue())
                .sum();
    }
}
