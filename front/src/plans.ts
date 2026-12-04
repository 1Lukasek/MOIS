import { useEffect, useRef, useState } from "react";
import {
  ApiError,
  addPlanExercise,
  addWorkout as addWorkoutRequest,
  clearProgress,
  createPlan,
  deletePlan,
  deletePlanExercise,
  deleteWorkout,
  getPlan,
  getProgress,
  logSets as logSetsRequest,
  markExerciseDone,
  movePlanExercise,
  rateExercise,
  saveCurrentPlan,
  updatePlanExercise,
  updateWorkout,
  type AddExerciseRequest,
  type CreatePlanRequest,
  type DayProgress,
  type Direction,
  type Effort,
  type Prescription,
  type SetInput,
  type TrainingPlan,
  type WorkoutRequest,
} from "./api";

/**
 * Ticks of one day, for the dashboard and the workout detail. Reloads when the day or the plan changes; without a
 * plan there is nothing to show. Ticking shows at once and the requests run one after another, so quick clicks can't
 * race; when the server refuses one, the day is loaded again.
 */
export function useDayProgress(
  token: string | null,
  enabled: boolean,
  date: string,
  plan: TrainingPlan | null,
  onUnauthorized: () => void,
) {
  const [progress, setProgress] = useState<DayProgress | null>(null);
  const [error, setError] = useState("");
  const queue = useRef<Promise<void>>(Promise.resolve());
  const planId = plan?.id ?? null;

  function fail(cause: unknown, fallback: string) {
    if (cause instanceof ApiError && cause.status === 401) {
      onUnauthorized();
      return;
    }
    setError(cause instanceof Error ? cause.message : fallback);
  }

  useEffect(() => {
    if (!enabled || !token) return;
    if (planId === null) {
      setProgress(null);
      return;
    }

    let cancelled = false;
    setError("");
    getProgress(token, date)
      .then((loaded) => {
        if (!cancelled) setProgress(loaded);
      })
      .catch((cause: unknown) => {
        if (!cancelled) fail(cause, "Průběh tréninku se nepodařilo načíst.");
      });

    return () => {
      cancelled = true;
    };
  }, [enabled, token, date, planId]);

  return {
    progress,
    error,

    async toggle(itemId: number, done: boolean) {
      if (!token || !progress) return;
      setError("");
      setProgress((current) => current && {
        ...current,
        doneItemIds: done
          ? [...current.doneItemIds.filter((id) => id !== itemId), itemId]
          : current.doneItemIds.filter((id) => id !== itemId),
      });
      const request = async () => {
        try {
          setProgress(await markExerciseDone(token, itemId, date, done));
        } catch (cause) {
          fail(cause, "Cvik se nepodařilo odškrtnout.");
          try {
            setProgress(await getProgress(token, date));
          } catch {
            // what is shown stays; the error above says what went wrong
          }
        }
      };
      queue.current = queue.current.then(request);
      await queue.current;
    },

    /** Logs the sets of an exercise, which also ticks it off. Tells whether it worked. */
    async logSets(itemId: number, sets: SetInput[], effort: Effort | null): Promise<boolean> {
      if (!token) return false;
      setError("");
      await queue.current;
      try {
        setProgress(await logSetsRequest(token, itemId, date, sets, effort));
        return true;
      } catch (cause) {
        fail(cause, "Série se nepodařilo zapsat.");
        return false;
      }
    },

    /** Keeps how hard a timed exercise was; null takes the rating back. */
    async rate(itemId: number, effort: Effort | null) {
      if (!token) return;
      setError("");
      await queue.current;
      try {
        setProgress(await rateExercise(token, itemId, date, effort));
      } catch (cause) {
        fail(cause, "Hodnocení se nepodařilo uložit.");
      }
    },

    /** Takes back every tick of the day, which also unlocks the workout. Tells whether it worked. */
    async clear(): Promise<boolean> {
      if (!token) return false;
      setError("");
      await queue.current;
      try {
        setProgress(await clearProgress(token, date));
        return true;
      } catch (cause) {
        fail(cause, "Trénink se nepodařilo odemknout.");
        return false;
      }
    },
  };
}

/**
 * The user's plan and every change to it. Loads once enabled.
 * Actions return whether they worked; the reason of a failure is in error.
 */
export function useTrainingPlan(token: string | null, enabled: boolean, onUnauthorized: () => void) {
  const [plan, setPlan] = useState<TrainingPlan | null>(null);
  const [loaded, setLoaded] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  function fail(cause: unknown, fallback: string) {
    if (cause instanceof ApiError && cause.status === 401) {
      onUnauthorized();
      return;
    }
    setError(cause instanceof Error ? cause.message : fallback);
  }

  useEffect(() => {
    if (!enabled || !token || loaded) return;

    let cancelled = false;
    getPlan(token)
      .then((current) => {
        if (cancelled) return;
        setPlan(current);
        setLoaded(true);
      })
      .catch((cause: unknown) => {
        if (!cancelled) fail(cause, "Plán se nepodařilo načíst.");
      });

    return () => {
      cancelled = true;
    };
  }, [enabled, token, loaded]);

  /** Runs the change and shows the plan it returns (null when the plan is gone). */
  async function run(fallback: string, change: (auth: string) => Promise<TrainingPlan | null>): Promise<boolean> {
    if (!token) return false;
    setBusy(true);
    setError("");
    try {
      setPlan(await change(token));
      return true;
    } catch (cause) {
      fail(cause, fallback);
      return false;
    } finally {
      setBusy(false);
    }
  }

  return {
    plan,
    loaded,
    busy,
    error,

    /** Forgets everything, e.g. on sign-out. */
    reset() {
      setPlan(null);
      setLoaded(false);
      setBusy(false);
      setError("");
    },

    /** Hides the last error, e.g. when a dialog is cancelled. */
    dismiss() {
      setError("");
    },

    /** Fetches the plan again, e.g. to see which workouts the ticks have locked. The server enforces the lock anyway, so a failed refresh keeps what is shown. */
    async refresh() {
      if (!token || !loaded) return;
      try {
        setPlan(await getPlan(token));
      } catch (cause) {
        if (cause instanceof ApiError && cause.status === 401) onUnauthorized();
      }
    },

    /** The new plan replaces the current one, which stays stored but is no longer shown. */
    create: (request: CreatePlanRequest) =>
      run("Plán se nepodařilo vytvořit.", (auth) => createPlan(auth, request)),

    /** The plan only disappears from sight, it stays stored. */
    remove: () =>
      run("Plán se nepodařilo smazat.", async (auth) => {
        await deletePlan(auth);
        return null;
      }),

    /** Saves a copy of the current plan for later; the plan itself is unchanged. Tells whether it worked. */
    async save(name: string | null): Promise<boolean> {
      if (!token) return false;
      setBusy(true);
      setError("");
      try {
        await saveCurrentPlan(token, name);
        return true;
      } catch (cause) {
        fail(cause, "Plán se nepodařilo uložit.");
        return false;
      } finally {
        setBusy(false);
      }
    },

    /** Gives the id of the new workout, or null on failure. */
    async addWorkout(request: WorkoutRequest): Promise<number | null> {
      const known = new Set(plan?.days.map((day) => day.id));
      let added: number | null = null;
      const ok = await run("Trénink se nepodařilo přidat.", async (auth) => {
        const updated = await addWorkoutRequest(auth, request);
        added = updated.days.find((day) => !known.has(day.id))?.id ?? null;
        return updated;
      });
      return ok ? added : null;
    },

    updateWorkout: (dayId: number, request: WorkoutRequest) =>
      run("Trénink se nepodařilo upravit.", (auth) => updateWorkout(auth, dayId, request)),

    removeWorkout: (dayId: number) =>
      run("Trénink se nepodařilo smazat.", (auth) => deleteWorkout(auth, dayId)),

    addExercise: (dayId: number, request: AddExerciseRequest) =>
      run("Cvik se nepodařilo přidat.", (auth) => addPlanExercise(auth, dayId, request)),

    updateExercise: (dayId: number, itemId: number, prescription: Prescription) =>
      run("Cvik se nepodařilo upravit.", (auth) => updatePlanExercise(auth, dayId, itemId, prescription)),

    removeExercise: (dayId: number, itemId: number) =>
      run("Cvik se nepodařilo odebrat.", (auth) => deletePlanExercise(auth, dayId, itemId)),

    moveExercise: (dayId: number, itemId: number, direction: Direction) =>
      run("Cvik se nepodařilo přesunout.", (auth) => movePlanExercise(auth, dayId, itemId, direction)),
  };
}
