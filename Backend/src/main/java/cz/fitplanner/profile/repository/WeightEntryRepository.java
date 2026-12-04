package cz.fitplanner.profile.repository;

import cz.fitplanner.profile.entity.WeightEntry;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WeightEntryRepository extends JpaRepository<WeightEntry, Long> {

    Optional<WeightEntry> findByUserIdAndMeasuredOn(Long userId, LocalDate measuredOn);

    /** The oldest first. */
    List<WeightEntry> findAllByUserIdOrderByMeasuredOn(Long userId);
}
