package cz.fitplanner.training.repository;

import cz.fitplanner.training.entity.SessionExercise;
import cz.fitplanner.training.entity.SessionSet;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SessionSetRepository extends JpaRepository<SessionSet, Long> {

    /**
     * Per wger exercise id, what the user did before the day: the heaviest weight, the best estimated one-rep max
     * (Epley) and the most reps with body weight only. A value is null when there was no such set. Rows: id, weight,
     * one-rep max, reps.
     */
    @Query("""
            select e.exerciseId,
                   max(case when s.weightKg > 0 then s.weightKg end),
                   max(case when s.weightKg > 0 then s.weightKg * (1 + s.reps / 30.0) end),
                   max(case when s.weightKg is null or s.weightKg = 0 then s.reps end)
            from SessionSet s join s.exercise e join e.session w
            where w.userId = :userId and w.doneOn < :before and e.exerciseId in :exerciseIds
            group by e.exerciseId""")
    List<Object[]> bestsBefore(@Param("userId") Long userId, @Param("before") LocalDate before,
                               @Param("exerciseIds") Collection<Integer> exerciseIds);

    /** The exercise with logged sets that was done last before the day, for the wger exercise id (page of one). */
    @Query("""
            select e from SessionExercise e join e.session w
            where w.userId = :userId and w.doneOn < :before and e.exerciseId = :exerciseId
              and exists (select 1 from SessionSet s where s.exercise = e)
            order by w.doneOn desc""")
    List<SessionExercise> latestWithSets(@Param("userId") Long userId, @Param("exerciseId") Integer exerciseId,
                                         @Param("before") LocalDate before, Pageable pageable);

    /**
     * The timed exercise that was ticked off last before the day, for the wger exercise id and the seconds the plan
     * gave it then (page of one). Records from before plannedSeconds was kept hold the plan's seconds in
     * durationSeconds.
     */
    @Query("""
            select e from SessionExercise e join e.session w
            where w.userId = :userId and w.doneOn < :before and e.exerciseId = :exerciseId and e.doneAt is not null
              and e.role = cz.fitplanner.training.entity.ExerciseRole.TIMED
              and coalesce(e.plannedSeconds, e.durationSeconds) = :plannedSeconds
            order by w.doneOn desc""")
    List<SessionExercise> latestTimed(@Param("userId") Long userId, @Param("exerciseId") Integer exerciseId,
                                      @Param("plannedSeconds") Integer plannedSeconds,
                                      @Param("before") LocalDate before, Pageable pageable);
}
