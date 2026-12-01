package cz.fitplanner.exercises.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.HashSet;
import java.util.Set;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

/**
 * Local copy of a Wger exercise. Id = Wger exercise id. name = Czech(-English) display name,
 * nameEn = original Wger English name, description = Czech plain text (English from Wger until translated).
 */
@Entity
@Table(name = "exercise")
@Getter
@Setter
@NoArgsConstructor
public class Exercise {

    @Id
    private Integer id;

    @Column(nullable = false)
    private String name;

    private String nameEn;

    /** Fingerprint of the names, descriptions and labels this row was built from; null or outdated triggers a re-sync. */
    private String catalogVersion;

    @Column(columnDefinition = "TEXT")
    private String description;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private ExerciseCategory category;

    @ManyToMany
    @BatchSize(size = 100)
    @JoinTable(name = "exercise_muscle",
            joinColumns = @JoinColumn(name = "exercise_id"),
            inverseJoinColumns = @JoinColumn(name = "muscle_id"))
    private Set<Muscle> muscles = new HashSet<>();

    @ManyToMany
    @BatchSize(size = 100)
    @JoinTable(name = "exercise_muscle_secondary",
            joinColumns = @JoinColumn(name = "exercise_id"),
            inverseJoinColumns = @JoinColumn(name = "muscle_id"))
    private Set<Muscle> musclesSecondary = new HashSet<>();

    @ManyToMany
    @BatchSize(size = 100)
    @JoinTable(name = "exercise_equipment",
            joinColumns = @JoinColumn(name = "exercise_id"),
            inverseJoinColumns = @JoinColumn(name = "equipment_id"))
    private Set<Equipment> equipment = new HashSet<>();
}
