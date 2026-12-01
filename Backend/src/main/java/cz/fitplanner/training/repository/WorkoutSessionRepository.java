package cz.fitplanner.training.repository;

import cz.fitplanner.training.entity.WorkoutSession;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WorkoutSessionRepository extends JpaRepository<WorkoutSession, Long> {

    Optional<WorkoutSession> findByUserIdAndDoneOn(Long userId, LocalDate doneOn);

    /** Both days included. */
    List<WorkoutSession> findAllByUserIdAndDoneOnBetween(Long userId, LocalDate from, LocalDate to);

    /** From that day on, the latest first. */
    List<WorkoutSession> findAllByUserIdAndDoneOnGreaterThanEqualOrderByDoneOnDesc(Long userId, LocalDate from);

    /** How many workouts were recorded from the workouts of that plan. */
    @Query("select count(s) from WorkoutSession s where s.planDayId in (select d.id from PlanDay d where d.plan.id = :planId)")
    long countForPlan(@Param("planId") Long planId);
}
