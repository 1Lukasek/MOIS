package cz.fitplanner.meals.repository;

import cz.fitplanner.meals.entity.MealEntry;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MealEntryRepository extends JpaRepository<MealEntry, Long> {

    List<MealEntry> findAllByUser_IdAndDateOrderByTimeAscIdAsc(long userId, LocalDate date);

    Optional<MealEntry> findByIdAndUser_Id(long id, long userId);
}
