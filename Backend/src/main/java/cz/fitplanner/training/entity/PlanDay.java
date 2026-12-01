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

@Entity
@Table(name = "plan_day")
@Getter
@Setter
@NoArgsConstructor
public class PlanDay {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id")
    private TrainingPlan plan;

    /** Creation order within the plan, only used for sorting. */
    private int dayIndex;

    /** ISO weekday, 1 = Monday. A weekday can hold several workouts. */
    private int weekday;

    /** Null for workouts the user added. */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private DayType dayType;

    /** Title chosen by the user. Null on days stored before names existed: the day type title is used then. */
    @Column(length = 100)
    private String name;

    /** Optional free text about the aim of the workout. */
    @Column(length = 200)
    private String focus;

    private int estimatedMinutes;

    /** Set when the user deletes the workout: it disappears from the app but stays stored with its exercises. */
    private Instant deletedAt;

    @OneToMany(mappedBy = "day", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder")
    @BatchSize(size = 50)
    private List<PlanExercise> exercises = new ArrayList<>();

    /** Exercises the user has not removed, in order. */
    public List<PlanExercise> activeExercises() {
        return exercises.stream().filter(e -> e.getDeletedAt() == null).toList();
    }
}
