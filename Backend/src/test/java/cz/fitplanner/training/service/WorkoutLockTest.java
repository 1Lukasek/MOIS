package cz.fitplanner.training.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.entity.WorkoutSession;
import cz.fitplanner.training.repository.WorkoutSessionRepository;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class WorkoutLockTest {

    /** The lock follows today's weekday, so the tests take weekdays relative to it. */
    private static final int TODAY = LocalDate.now().getDayOfWeek().getValue();
    private static final int OTHER = TODAY % 7 + 1;

    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final WorkoutLock lock = new WorkoutLock(sessions);

    @Test
    void withoutARecordOfTodayNothingIsLocked() {
        assertTrue(lock.lockedWeekday(5L).isEmpty());
        assertDoesNotThrow(() -> lock.requireDayUnlocked(5L, day(10L, TODAY)));
        assertDoesNotThrow(() -> lock.requireWeekdayUnlocked(5L, TODAY));
    }

    @Test
    void todaysWeekdayIsLockedOnceTodayHasARecord() {
        startedToday();

        assertEquals(Optional.of(TODAY), lock.lockedWeekday(5L));
        ApiException ex = assertThrows(ApiException.class, () -> lock.requireDayUnlocked(5L, day(10L, TODAY)));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals(WorkoutLock.DAY_LOCKED, ex.getMessage());
        assertEquals(WorkoutLock.DAY_LOCKED,
                assertThrows(ApiException.class, () -> lock.requireWeekdayUnlocked(5L, TODAY)).getMessage());
        assertDoesNotThrow(() -> lock.requireDayUnlocked(5L, day(11L, OTHER)));
        assertDoesNotThrow(() -> lock.requireWeekdayUnlocked(5L, OTHER));
    }

    @Test
    void itIsTheDayThatIsLockedNotTheWorkoutTheRecordCameFrom() {
        startedToday();

        assertThrows(ApiException.class, () -> lock.requireDayUnlocked(5L, day(151L, TODAY)));
    }

    @Test
    void onlyTheRecordOfTodayLocks() {
        lock.lockedWeekday(5L);

        verify(sessions).findByUserIdAndDoneOn(5L, LocalDate.now());
    }

    /** The record was made in a workout of some plan (id 119), not necessarily one that is in the plan now. */
    private void startedToday() {
        WorkoutSession session = new WorkoutSession();
        session.setUserId(5L);
        session.setDoneOn(LocalDate.now());
        session.setPlanDayId(119L);
        when(sessions.findByUserIdAndDoneOn(5L, LocalDate.now())).thenReturn(Optional.of(session));
    }

    private static PlanDay day(long id, int weekday) {
        PlanDay day = new PlanDay();
        day.setId(id);
        day.setWeekday(weekday);
        return day;
    }
}
