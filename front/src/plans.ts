import { useEffect, useState } from "react";
import {
  ApiError,
  addPlanExercise,
  addWorkout as addWorkoutRequest,
  createPlan,
  deletePlan,
  deletePlanExercise,
  deleteWorkout,
  getPlan,
  getProgress,
  markExerciseDone,
  movePlanExercise,
  updatePlanExercise,
  updateWorkout,
  type AddExerciseRequest,
  type CreatePlanRequest,
  type DayProgress,
  type Direction,
  type Prescription,
  type TrainingPlan,
  type WorkoutRequest,
} from "./api";

/**
 * Ticks of one day for the dashboard. Reloads when the day or the plan changes; without a plan there is nothing
 * to show. Ticking shows at once and is taken back if the server refuses.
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

  function fail(cause: unknown, fallback: string) {
    if (cause instanceof ApiError && cause.status === 401) {
      onUnauthorized();
      return;
    }
    setError(cause instanceof Error ? cause.message : fallback);
  }

  useEffect(() => {
    if (!enabled || !token) return;
    if (!plan) {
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
  }, [enabled, token, date, plan]);

  return {
    progress,
    error,

    async toggle(itemId: number, done: boolean) {
      if (!token || !progress) return;
      const before = progress;
      setError("");
      setProgress({
        ...progress,
        doneItemIds: done ? [...progress.doneItemIds, itemId] : progress.doneItemIds.filter((id) => id !== itemId),
      });
      try {
        setProgress(await markExerciseDone(token, itemId, date, done));
      } catch (cause) {
        setProgress(before);
        fail(cause, "Cvik se nepodařilo odškrtnout.");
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
