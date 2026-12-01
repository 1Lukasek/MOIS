package cz.fitplanner.training.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.common.PageResponse;
import cz.fitplanner.exercises.service.ExerciseService;
import cz.fitplanner.training.dto.TrainingDtos.HistoryEntry;
import cz.fitplanner.training.dto.TrainingDtos.LoggedExercise;
import cz.fitplanner.training.dto.TrainingDtos.WorkoutRecord;
import cz.fitplanner.training.entity.ExerciseRole;
import cz.fitplanner.training.entity.SessionExercise;
import cz.fitplanner.training.entity.SessionSet;
import cz.fitplanner.training.entity.WorkoutSession;
import cz.fitplanner.training.repository.SessionSetRepository;
import cz.fitplanner.training.repository.WorkoutSessionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

class TrainingHistoryServiceTest {

    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final ExerciseService exercises = mock(ExerciseService.class);
    private final SessionSetRepository setRepository = mock(SessionSetRepository.class);
    private final TrainingHistoryService history = new TrainingHistoryService(sessions,
            new PlanMapper(exercises, new TemplateCatalog(), new WorkoutLock(sessions)), new PersonalBests(setRepository));

    @Test
    void listsTheLatestWorkoutsWithWhatWasDone() {
        WorkoutSession chest = workout(8L, LocalDate.of(2026, 11, 30), "Hrudník");
        chest.getExercises().add(exercise(chest, 100L, 0, ExerciseRole.MAIN, 4, true));
        chest.getExercises().add(exercise(chest, 101L, 1, ExerciseRole.ACCESSORY, 3, true));
        chest.getExercises().add(exercise(chest, 102L, 2, ExerciseRole.CARDIO, 1, true));
        chest.getExercises().add(exercise(chest, 103L, 3, ExerciseRole.ACCESSORY, 3, false));
        logSet(chest.getExercises().getFirst(), 8, "60");
        logSet(chest.getExercises().getFirst(), 8, "62.5");
        logSet(chest.getExercises().get(1), 12, null);
        WorkoutSession back = workout(7L, LocalDate.of(2026, 11, 27), "Záda");
        back.getExercises().add(exercise(back, 104L, 0, ExerciseRole.MAIN, 5, false));
        when(sessions.findAllByUserId(eq(5L), any())).thenAnswer(inv ->
                new PageImpl<>(List.of(chest, back), (Pageable) inv.getArgument(1), 7));

        PageResponse<HistoryEntry> page = history.list(5L, 0, 2);

        assertEquals(7, page.total());
        assertEquals(0, page.page());
        assertEquals(2, page.size());
        HistoryEntry first = page.items().getFirst();
        assertEquals(new HistoryEntry(8L, LocalDate.of(2026, 11, 30), "Hrudník", 3, 4, 7, 980.0), first,
                "cardio is ticked off but has no sets, volume is 8 x 60 + 8 x 62.5 and body weight adds nothing");
        assertEquals(new HistoryEntry(7L, LocalDate.of(2026, 11, 27), "Záda", 0, 1, 0, 0.0), page.items().get(1));
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(sessions).findAllByUserId(eq(5L), pageable.capture());
        assertEquals(Sort.by(Sort.Direction.DESC, "doneOn"), pageable.getValue().getSort(), "the latest day first");
    }

    @Test
    void keepsThePageAndItsSizeWithinLimits() {
        when(sessions.findAllByUserId(eq(5L), any())).thenAnswer(inv -> Page.empty((Pageable) inv.getArgument(1)));

        history.list(5L, -3, 500);
        history.list(5L, 2, 0);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(sessions, times(2)).findAllByUserId(eq(5L), pageable.capture());
        assertEquals(0, pageable.getAllValues().get(0).getPageNumber());
        assertEquals(TrainingHistoryService.MAX_PAGE_SIZE, pageable.getAllValues().get(0).getPageSize());
        assertEquals(2, pageable.getAllValues().get(1).getPageNumber());
        assertEquals(1, pageable.getAllValues().get(1).getPageSize());
    }

    @Test
    void aRecordShowsTheWorkoutAsItWasPlannedWithWhatWasTickedOff() {
        WorkoutSession chest = workout(8L, LocalDate.of(2026, 11, 30), "Hrudník");
        chest.setPlanDayId(119L);
        chest.getExercises().add(exercise(chest, 100L, 0, ExerciseRole.MAIN, 4, true));
        chest.getExercises().add(exercise(chest, 101L, 1, ExerciseRole.ACCESSORY, 3, false));
        logSet(chest.getExercises().getFirst(), 5, "80");
        when(sessions.findByIdAndUserId(8L, 5L)).thenReturn(Optional.of(chest));

        WorkoutRecord record = history.get(5L, 8L);

        assertEquals("Hrudník", record.title());
        assertEquals(LocalDate.of(2026, 11, 30), record.date());
        assertEquals(List.of(100L, 101L), record.exercises().stream().map(e -> e.exercise().id()).toList());
        assertEquals(List.of(true, false), record.exercises().stream().map(LoggedExercise::done).toList());
        assertEquals(1, record.exercises().getFirst().sets().size());
        assertEquals(400.0, record.volumeKg(), 1e-9);
    }

    @Test
    void aRecordOfSomeoneElseOrOfNobodyIsNotFound() {
        when(sessions.findByIdAndUserId(8L, 5L)).thenReturn(Optional.of(workout(8L, LocalDate.of(2026, 11, 30), "Hrudník")));

        for (long[] ids : new long[][] {{5L, 9L}, {6L, 8L}}) {
            ApiException read = assertThrows(ApiException.class, () -> history.get(ids[0], ids[1]));
            ApiException remove = assertThrows(ApiException.class, () -> history.delete(ids[0], ids[1]));
            assertEquals(HttpStatus.NOT_FOUND, read.getStatus());
            assertEquals(TrainingHistoryService.NOT_FOUND, read.getMessage());
            assertEquals(HttpStatus.NOT_FOUND, remove.getStatus());
        }
        verify(sessions, never()).delete(any());
    }

    @Test
    void deletingRemovesTheRecordOfTheUser() {
        WorkoutSession chest = workout(8L, LocalDate.of(2026, 11, 30), "Hrudník");
        when(sessions.findByIdAndUserId(8L, 5L)).thenReturn(Optional.of(chest));

        history.delete(5L, 8L);

        verify(sessions).delete(chest);
    }

    private static void logSet(SessionExercise exercise, int reps, String weight) {
        SessionSet set = new SessionSet();
        set.setExercise(exercise);
        set.setSetNumber(exercise.getLoggedSets().size() + 1);
        set.setReps(reps);
        set.setWeightKg(weight == null ? null : new BigDecimal(weight));
        exercise.getLoggedSets().add(set);
    }

    private static WorkoutSession workout(long id, LocalDate date, String title) {
        WorkoutSession session = new WorkoutSession();
        session.setId(id);
        session.setUserId(5L);
        session.setDoneOn(date);
        session.setTitle(title);
        return session;
    }

    private static SessionExercise exercise(WorkoutSession session, long planExerciseId, int order, ExerciseRole role,
                                            int sets, boolean done) {
        SessionExercise item = new SessionExercise();
        item.setSession(session);
        item.setPlanExerciseId(planExerciseId);
        item.setSortOrder(order);
        item.setExerciseId(73);
        item.setRole(role);
        item.setSets(sets);
        item.setRepsMin(8);
        item.setRepsMax(12);
        item.setRestSeconds(60);
        item.setDurationSeconds(role == ExerciseRole.CARDIO ? 600 : null);
        item.setDoneAt(done ? Instant.now() : null);
        return item;
    }
}
