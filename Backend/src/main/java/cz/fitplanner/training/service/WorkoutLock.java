package cz.fitplanner.training.service;

import cz.fitplanner.common.ApiException;
import cz.fitplanner.training.entity.PlanDay;
import cz.fitplanner.training.repository.WorkoutSessionRepository;
import java.time.LocalDate;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Today is locked once an exercise has been ticked off today (a record of today exists): the plan's workout on
 * today's weekday can't be edited, moved or deleted, and no workout can be added or moved onto that weekday, until the
 * ticks are taken back. It is the day that is locked, whichever plan the ticks came from, so replacing the plan after
 * the first tick doesn't open today's workout again. Earlier days need no lock, they are kept as records apart from
 * the plan, and later days have nothing ticked. Nothing is stored: the lock follows from today's record.
 */
@Component
@RequiredArgsConstructor
class WorkoutLock {

    static final String DAY_LOCKED = "Dnešní trénink už máte rozcvičený, proto je zamčený. "
            + "Odemkněte ho odebráním odškrtnutí, nebo počkejte do zítřka.";

    private final WorkoutSessionRepository sessions;

    /** The ISO weekday that is locked right now (today's), or empty while nothing is ticked off today. */
    Optional<Integer> lockedWeekday(long userId) {
        LocalDate today = LocalDate.now();
        return sessions.findByUserIdAndDoneOn(userId, today).map(record -> today.getDayOfWeek().getValue());
    }

    void requireDayUnlocked(long userId, PlanDay day) {
        requireWeekdayUnlocked(userId, day.getWeekday());
    }

    /** For anything that would change or put a workout on that weekday. */
    void requireWeekdayUnlocked(long userId, int weekday) {
        if (lockedWeekday(userId).filter(locked -> locked == weekday).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, DAY_LOCKED);
        }
    }
}
