import type { HistoryEntry } from "./api";
import { Button } from "./ui";

/** "14. října", with the year when it isn't this one. */
export function historyDate(date: string): string {
  const day = new Date(`${date}T00:00:00`);
  const thisYear = day.getFullYear() === new Date().getFullYear();
  return day.toLocaleDateString("cs-CZ", { day: "numeric", month: "long", ...(thisYear ? {} : { year: "numeric" }) });
}

/** The workouts that were done: title, day, sets of the exercises ticked off, and how many exercises of them. */
export function HistoryTable({ entries, onOpen }: { entries: HistoryEntry[]; onOpen: (id: number) => void }) {
  return (
    <div className="history-table">
      <div className="history-head"><span>Trénink</span><span>Datum</span><span>Série</span><span>Cviky</span></div>
      {entries.map((entry) => (
        <Button className="history-row history-row-button" key={entry.id} onClick={() => onOpen(entry.id)}>
          <span>{entry.title}</span>
          <span>{historyDate(entry.date)}</span>
          <span>{entry.setsDone}</span>
          <span className={entry.exercisesDone < entry.exercisesTotal ? "partial" : ""}>{entry.exercisesDone} / {entry.exercisesTotal}</span>
        </Button>
      ))}
    </div>
  );
}

/** "ÚT" for a date. */
export function weekdayShort(date: string): string {
  return new Date(`${date}T00:00:00`).toLocaleDateString("cs-CZ", { weekday: "short" }).toLocaleUpperCase("cs");
}
