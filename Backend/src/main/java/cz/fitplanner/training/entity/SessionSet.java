package cz.fitplanner.training.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A set the user logged for an exercise of a workout record: how many reps with how much weight. */
@Entity
@Table(name = "session_set")
@Getter
@Setter
@NoArgsConstructor
public class SessionSet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_exercise_id")
    private SessionExercise exercise;

    /** 1 for the first set of the exercise. */
    private int setNumber;

    private int reps;

    /** Load in kg, null for a set with body weight only. */
    @Column(precision = 7, scale = 2)
    private BigDecimal weightKg;
}
