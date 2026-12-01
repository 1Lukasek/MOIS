package cz.fitplanner.training.repository;

import cz.fitplanner.training.entity.PlanStatus;
import cz.fitplanner.training.entity.TrainingPlan;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TrainingPlanRepository extends JpaRepository<TrainingPlan, Long> {

    Optional<TrainingPlan> findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(Long userId, PlanStatus status);

    List<TrainingPlan> findAllByUserIdAndStatus(Long userId, PlanStatus status);

    /** The copies the user saved for later and did not delete, newest first. */
    List<TrainingPlan> findAllByUserIdAndSavedAtIsNotNullAndDeletedAtIsNullOrderByCreatedAtDescIdDesc(Long userId);

    Optional<TrainingPlan> findByIdAndUserId(Long id, Long userId);

    /**
     * Plans in that status that were neither saved nor deleted and have at least one workout recorded from them: the ones
     * that were followed, newest first.
     */
    @Query("""
            select p from TrainingPlan p
            where p.userId = :userId and p.status = :status and p.savedAt is null and p.deletedAt is null
              and exists (select 1 from PlanDay d, WorkoutSession s where d.plan = p and s.planDayId = d.id)
            order by p.createdAt desc, p.id desc""")
    List<TrainingPlan> findUsed(@Param("userId") Long userId, @Param("status") PlanStatus status);
}
