package cz.fitplanner.training.repository;

import cz.fitplanner.training.entity.ExerciseCompletion;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExerciseCompletionRepository extends JpaRepository<ExerciseCompletion, Long> {

    /** Both days included. */
    List<ExerciseCompletion> findAllByUserIdAndDoneOnBetween(Long userId, LocalDate from, LocalDate to);

    Optional<ExerciseCompletion> findByPlanExerciseIdAndDoneOn(Long planExerciseId, LocalDate doneOn);
}
