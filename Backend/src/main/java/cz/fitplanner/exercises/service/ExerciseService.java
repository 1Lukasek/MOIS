package cz.fitplanner.exercises.service;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.common.PageResponse;
import cz.fitplanner.exercises.dto.ExerciseDtos.ExerciseDetail;
import cz.fitplanner.exercises.dto.ExerciseDtos.ExerciseSummary;
import cz.fitplanner.exercises.dto.ExerciseDtos.Filters;
import cz.fitplanner.exercises.dto.ExerciseDtos.Named;
import cz.fitplanner.exercises.entity.Equipment;
import cz.fitplanner.exercises.entity.Exercise;
import cz.fitplanner.exercises.entity.ExerciseCategory;
import cz.fitplanner.exercises.entity.Muscle;
import cz.fitplanner.exercises.repository.EquipmentRepository;
import cz.fitplanner.exercises.repository.ExerciseCategoryRepository;
import cz.fitplanner.exercises.repository.ExerciseRepository;
import cz.fitplanner.exercises.repository.MuscleRepository;
import java.text.Collator;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ExerciseService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Collator CZ_COLLATOR = Collator.getInstance(Locale.forLanguageTag("cs"));
    private static final Comparator<Named> BY_NAME = Comparator.comparing(Named::name, CZ_COLLATOR);

    private final ExerciseRepository exerciseRepository;
    private final MuscleRepository muscleRepository;
    private final EquipmentRepository equipmentRepository;
    private final ExerciseCategoryRepository categoryRepository;

    /**
     * Czech or English name contains q (case and diacritics ignored by the database collation).
     * muscleId matches the primary muscles. Sorted by name.
     */
    @Transactional(readOnly = true)
    public PageResponse<ExerciseSummary> search(String q, Integer categoryId, Integer muscleId,
                                                Integer equipmentId, int page, int size) {
        Specification<Exercise> spec = Specification.unrestricted();
        if (q != null && !q.isBlank()) {
            spec = spec.and(nameContains(q.trim()));
        }
        if (categoryId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("category").get("id"), categoryId));
        }
        if (muscleId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.join("muscles").get("id"), muscleId));
        }
        if (equipmentId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.join("equipment").get("id"), equipmentId));
        }

        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by("name"));
        return PageResponse.of(exerciseRepository.findAll(spec, pageable).map(ExerciseService::toSummary));
    }

    @Transactional(readOnly = true)
    public ExerciseDetail get(int id) {
        Exercise e = exerciseRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Cvik nenalezen."));
        return new ExerciseDetail(e.getId(), e.getName(), e.getDescription(),
                category(e.getCategory()), muscles(e.getMuscles()), muscles(e.getMusclesSecondary()),
                equipment(e.getEquipment()));
    }

    /** Summaries of the given exercises by id. Ids that are not in the catalog are absent. */
    @Transactional(readOnly = true)
    public Map<Integer, ExerciseSummary> summaries(Collection<Integer> ids) {
        Map<Integer, ExerciseSummary> result = new HashMap<>();
        exerciseRepository.findAllById(ids).forEach(e -> result.put(e.getId(), toSummary(e)));
        return result;
    }

    @Transactional(readOnly = true)
    public Filters filters() {
        return new Filters(
                categoryRepository.findAll().stream()
                        .map(c -> new Named(c.getId(), c.getName())).sorted(BY_NAME).toList(),
                muscleRepository.findAll().stream()
                        .map(m -> new Named(m.getId(), m.getName())).sorted(BY_NAME).toList(),
                equipmentRepository.findAll().stream()
                        .map(e -> new Named(e.getId(), e.getName())).sorted(BY_NAME).toList());
    }

    private static Specification<Exercise> nameContains(String q) {
        String pattern = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return (root, query, cb) -> cb.or(
                cb.like(root.get("name"), pattern, '\\'),
                cb.like(root.get("nameEn"), pattern, '\\'));
    }

    private static ExerciseSummary toSummary(Exercise e) {
        return new ExerciseSummary(e.getId(), e.getName(), category(e.getCategory()),
                muscles(e.getMuscles()), muscles(e.getMusclesSecondary()), equipment(e.getEquipment()));
    }

    private static Named category(ExerciseCategory c) {
        return c == null ? null : new Named(c.getId(), c.getName());
    }

    private static List<Named> muscles(Collection<Muscle> muscles) {
        return muscles.stream().map(m -> new Named(m.getId(), m.getName())).sorted(BY_NAME).toList();
    }

    private static List<Named> equipment(Collection<Equipment> equipment) {
        return equipment.stream().map(e -> new Named(e.getId(), e.getName())).sorted(BY_NAME).toList();
    }
}
