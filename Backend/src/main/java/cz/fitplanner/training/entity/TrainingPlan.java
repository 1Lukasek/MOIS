package cz.fitplanner.training.entity;

import cz.fitplanner.profile.entity.ExperienceLevel;
import cz.fitplanner.profile.entity.Goal;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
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

/**
 * Weekly plan of a user. level, goal, daysPerWeek, workoutMinutes and setup are the settings a generated plan was
 * made from, null for manual plans. Columns added later are nullable so that plans stored earlier stay readable.
 */
@Entity
@Table(name = "training_plan", indexes = @Index(name = "idx_plan_user_status", columnList = "user_id, status"))
@Getter
@Setter
@NoArgsConstructor
public class TrainingPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Account id (users.id), no entity link to the auth module. */
    @Column(nullable = false)
    private Long userId;

    /** Null on plans created before manual plans existed: all of them were generated. */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private PlanSource source;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false)
    private PlanStatus status = PlanStatus.ACTIVE;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private ExperienceLevel level;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private Goal goal;

    private Integer daysPerWeek;

    private Integer workoutMinutes;

    /** Key of the equipment setup the templates were picked for, e.g. GYM. */
    private String setup;

    @OneToMany(mappedBy = "plan", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("dayIndex")
    @BatchSize(size = 20)
    private List<PlanDay> days = new ArrayList<>();

    /** Workouts the user has not deleted. */
    public List<PlanDay> activeDays() {
        return days.stream().filter(d -> d.getDeletedAt() == null).toList();
    }
}
