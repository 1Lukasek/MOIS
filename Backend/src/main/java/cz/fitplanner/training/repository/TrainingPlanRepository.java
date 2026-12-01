package cz.fitplanner.training.repository;

import cz.fitplanner.training.entity.PlanStatus;
import cz.fitplanner.training.entity.TrainingPlan;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TrainingPlanRepository extends JpaRepository<TrainingPlan, Long> {

    Optional<TrainingPlan> findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(Long userId, PlanStatus status);

    List<TrainingPlan> findAllByUserIdAndStatus(Long userId, PlanStatus status);
}
