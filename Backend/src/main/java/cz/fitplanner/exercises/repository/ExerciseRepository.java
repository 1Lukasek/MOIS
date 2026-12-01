package cz.fitplanner.exercises.repository;

import cz.fitplanner.exercises.entity.Exercise;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExerciseRepository extends JpaRepository<Exercise, Integer>, JpaSpecificationExecutor<Exercise> {

    /** True when some row was built from other names, descriptions or labels than the current ones. */
    @Query("select count(e) > 0 from Exercise e where e.catalogVersion is null or e.catalogVersion <> :version")
    boolean existsOutdated(@Param("version") String version);

    /** Category is always shown, so it is loaded in the same query. */
    @Override
    @EntityGraph(attributePaths = "category")
    Page<Exercise> findAll(Specification<Exercise> spec, Pageable pageable);
}
