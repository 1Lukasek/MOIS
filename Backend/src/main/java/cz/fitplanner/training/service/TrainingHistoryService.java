package cz.fitplanner.training.service;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.common.PageResponse;
import cz.fitplanner.training.dto.TrainingDtos.HistoryEntry;
import cz.fitplanner.training.dto.TrainingDtos.WorkoutRecord;
import cz.fitplanner.training.entity.ExerciseRole;
import cz.fitplanner.training.entity.SessionExercise;
import cz.fitplanner.training.entity.WorkoutSession;
import cz.fitplanner.training.repository.WorkoutSessionRepository;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The workouts the user has done: the records made when exercises are ticked off, newest first. A record shows the
 * workout as it was planned that day and is independent of the plan, so the history stays whatever happens to the
 * plan. Deleting a record is the same as taking back all of its ticks.
 */
@Service
@RequiredArgsConstructor
public class TrainingHistoryService {

    static final int MAX_PAGE_SIZE = 50;
    static final String NOT_FOUND = "Záznam tréninku nenalezen.";

    private final WorkoutSessionRepository sessions;
    private final PlanMapper mapper;
    private final PersonalBests personalBests;

    @Transactional(readOnly = true)
    public PageResponse<HistoryEntry> list(long userId, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "doneOn"));
        return PageResponse.of(sessions.findAllByUserId(userId, pageable).map(TrainingHistoryService::toEntry));
    }

    @Transactional(readOnly = true)
    public WorkoutRecord get(long userId, long id) {
        WorkoutSession record = owned(userId, id);
        return mapper.toRecord(record, personalBests.of(record), Map.of(), Map.of());
    }

    @Transactional
    public void delete(long userId, long id) {
        sessions.delete(owned(userId, id));
    }

    private WorkoutSession owned(long userId, long id) {
        return sessions.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, NOT_FOUND));
    }

    /** Sets are the planned sets of the exercises that were ticked off; cardio has none. Volume is of the logged sets. */
    private static HistoryEntry toEntry(WorkoutSession session) {
        List<SessionExercise> done = session.getExercises().stream().filter(e -> e.getDoneAt() != null).toList();
        int sets = done.stream().filter(e -> e.getRole() != ExerciseRole.CARDIO).mapToInt(SessionExercise::getSets).sum();
        return new HistoryEntry(session.getId(), session.getDoneOn(), session.getTitle(), done.size(),
                session.getExercises().size(), sets, Math.round(session.volumeKg() * 10) / 10.0);
    }
}
