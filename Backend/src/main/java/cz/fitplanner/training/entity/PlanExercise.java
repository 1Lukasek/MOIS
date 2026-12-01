package cz.fitplanner.training.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "plan_exercise")
@Getter
@Setter
@NoArgsConstructor
public class PlanExercise {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "day_id")
    private PlanDay day;

    private int sortOrder;

    /** Wger exercise id (exercises module). Plain id without FK: the catalog sync may delete exercises. */
    private int exerciseId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private ExerciseRole role;

    private int sets;

    /** Rep range, null for timed and cardio exercises. */
    private Integer repsMin;

    private Integer repsMax;

    private int restSeconds;

    /** Seconds per set (TIMED) or in total (CARDIO), null for rep-based exercises. */
    private Integer durationSeconds;

    /** Set when the user removes the exercise: it disappears from the app but stays stored. */
    private Instant deletedAt;
}
