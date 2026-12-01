import { useEffect, useState } from "react";
import {
  ApiError,
  deleteHistoryRecord,
  getHistory,
  getHistoryRecord,
  type HistoryEntry,
  type WorkoutRecord,
} from "./api";

const PAGE_SIZE = 20;

/**
 * The workouts the user has done, the latest first, page by page, and the record that is open. The first page loads
 * whenever the history is enabled (the records change when exercises are ticked off elsewhere).
 */
export function useHistory(token: string | null, enabled: boolean, onUnauthorized: () => void) {
  const [items, setItems] = useState<HistoryEntry[]>([]);
  const [total, setTotal] = useState(0);
  const [loaded, setLoaded] = useState(false);
  const [version, setVersion] = useState(0);
  const [record, setRecord] = useState<WorkoutRecord | null>(null);
  const [loadingRecord, setLoadingRecord] = useState(false);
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
    if (!enabled || !token) return;

    let cancelled = false;
    getHistory(token, 0, PAGE_SIZE)
      .then((first) => {
        if (cancelled) return;
        setItems(first.items);
        setTotal(first.total);
        setLoaded(true);
        setError("");
      })
      .catch((cause: unknown) => {
        if (!cancelled) fail(cause, "Historii se nepodařilo načíst.");
      });

    return () => {
      cancelled = true;
    };
  }, [enabled, token, version]);

  return {
    items,
    total,
    loaded,
    hasMore: items.length < total,
    record,
    loadingRecord,
    busy,
    error,

    async loadMore() {
      if (!token || busy) return;
      setBusy(true);
      try {
        const next = await getHistory(token, Math.ceil(items.length / PAGE_SIZE), PAGE_SIZE);
        const known = new Set(items.map((entry) => entry.id));
        setItems([...items, ...next.items.filter((entry) => !known.has(entry.id))]);
        setTotal(next.total);
      } catch (cause) {
        fail(cause, "Starší tréninky se nepodařilo načíst.");
      } finally {
        setBusy(false);
      }
    },

    async openRecord(id: number) {
      if (!token) return;
      setLoadingRecord(true);
      setError("");
      try {
        setRecord(await getHistoryRecord(token, id));
      } catch (cause) {
        fail(cause, "Trénink se nepodařilo načíst.");
      } finally {
        setLoadingRecord(false);
      }
    },

    closeRecord() {
      setRecord(null);
    },

    /** Deletes the record, like taking back all of its ticks. Tells whether it worked. */
    async remove(id: number): Promise<boolean> {
      if (!token) return false;
      setBusy(true);
      setError("");
      try {
        await deleteHistoryRecord(token, id);
        setRecord(null);
        setVersion((current) => current + 1);
        return true;
      } catch (cause) {
        fail(cause, "Záznam se nepodařilo smazat.");
        return false;
      } finally {
        setBusy(false);
      }
    },

    /** Forgets everything, e.g. on sign-out. */
    reset() {
      setItems([]);
      setTotal(0);
      setLoaded(false);
      setRecord(null);
      setLoadingRecord(false);
      setBusy(false);
      setError("");
    },
  };
}
