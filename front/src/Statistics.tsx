import { useEffect, useState, type FormEvent } from "react";
import {
  ApiError,
  getTrainingStatistics,
  getWeightHistory,
  logWeight,
  type TrainingStatistics,
  type WeightHistory,
} from "./api";
import { ColumnChart, LineChart } from "./charts";
import { historyDate, volumeLabel } from "./HistoryTable";
import { bestLabel, kg } from "./sets";
import { Button, Icon } from "./ui";

type Period = 1 | 3 | 12;

const periods: { value: Period; label: string }[] = [
  { value: 1, label: "Poslední měsíc" },
  { value: 3, label: "3 měsíce" },
  { value: 12, label: "1 rok" },
];

const SHOWN_RECORDS = 5;

function localDateString(date: Date): string {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
}

const parse = (isoDate: string) => new Date(`${isoDate}T12:00:00`);

function addDays(isoDate: string, days: number): string {
  const date = parse(isoDate);
  date.setDate(date.getDate() + days);
  return localDateString(date);
}

/** The first day of a period of that many months ending today: 5 November to 4 December for one. */
function periodStart(today: string, months: number): string {
  const date = parse(today);
  const day = date.getDate();
  date.setDate(1);
  date.setMonth(date.getMonth() - months);
  date.setDate(Math.min(day, new Date(date.getFullYear(), date.getMonth() + 1, 0).getDate()));
  return addDays(localDateString(date), 1);
}

const shortDate = (isoDate: string) => `${parse(isoDate).getDate()}. ${parse(isoDate).getMonth() + 1}.`;

const signed = (value: number) => (value > 0 ? "+" : value < 0 ? "−" : "±") + kg(Math.abs(value));

function plural(count: number, one: string, few: string, many: string): string {
  if (count === 1) return one;
  return count >= 2 && count <= 4 ? few : many;
}

/** Workouts counted by week (Monday first), or by calendar month for a year; only days from from to today count. */
function workoutColumns(dates: string[], from: string, today: string, byMonth: boolean) {
  const columns: { key: string; label: string; value: number; detail: string }[] = [];
  let start = byMonth ? `${from.slice(0, 7)}-01` : addDays(from, -((parse(from).getDay() + 6) % 7));
  while (start <= today) {
    const next = byMonth
      ? localDateString(new Date(parse(start).getFullYear(), parse(start).getMonth() + 1, 1))
      : addDays(start, 7);
    // The first and the last week can be cut by the period, name only the days that are counted.
    const first = start < from ? from : start;
    const last = addDays(next, -1) > today ? today : addDays(next, -1);
    columns.push({
      key: start,
      label: byMonth ? `${parse(start).getMonth() + 1}/${parse(start).getFullYear()}` : shortDate(first),
      value: dates.filter((date) => date >= start && date < next).length,
      detail: byMonth
        ? parse(start).toLocaleDateString("cs-CZ", { month: "long", year: "numeric" })
        : `${shortDate(first)} – ${shortDate(last)}`,
    });
    start = next;
  }
  return columns;
}

/**
 * What the user has done over a period: workouts, volume, personal bests and progress per exercise from the workout
 * records, and the body weight, which can be entered here.
 */
export default function Statistics({ token, onUnauthorized }: { token: string; onUnauthorized: () => void }) {
  const [period, setPeriod] = useState<Period>(1);
  const [stats, setStats] = useState<TrainingStatistics | null>(null);
  const [weight, setWeight] = useState<WeightHistory | null>(null);
  const [error, setError] = useState("");
  const [exerciseId, setExerciseId] = useState<number | null>(null);
  const [input, setInput] = useState("");
  const [saving, setSaving] = useState(false);
  const [weightMessage, setWeightMessage] = useState("");

  function fail(cause: unknown, fallback: string, show: (message: string) => void) {
    if (cause instanceof ApiError && cause.status === 401) {
      onUnauthorized();
      return;
    }
    show(cause instanceof Error ? cause.message : fallback);
  }

  useEffect(() => {
    let cancelled = false;
    Promise.all([getTrainingStatistics(token), getWeightHistory(token)])
      .then(([statistics, history]) => {
        if (cancelled) return;
        setStats(statistics);
        setWeight(history);
      })
      .catch((cause: unknown) => {
        if (!cancelled) fail(cause, "Statistiky se nepodařilo načíst.", setError);
      });
    return () => {
      cancelled = true;
    };
  }, [token]);

  async function saveWeight(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSaving(true);
    setWeightMessage("");
    try {
      setWeight(await logWeight(token, localDateString(new Date()), Number(input.replace(",", "."))));
      setInput("");
      setWeightMessage("Dnešní váha je zapsaná.");
    } catch (cause) {
      fail(cause, "Váhu se nepodařilo uložit.", setWeightMessage);
    } finally {
      setSaving(false);
    }
  }

  if (!stats || !weight) {
    return (
      <section className="page-content">
        <article className="panel"><p role="status" className="text-sm">{error || "Načítám statistiky…"}</p></article>
      </section>
    );
  }

  const today = localDateString(new Date());
  const from = periodStart(today, period);
  const inPeriod = (date: string) => date >= from;
  // A weighing can be dated a day ahead: settings saved around midnight use the server's date.
  const end = weight.entries.reduce((latestDate, entry) => (entry.date > latestDate ? entry.date : latestDate), today);
  // The start of the period needs its own year when it reaches back over New Year.
  const fromYear = from.slice(0, 4) === today.slice(0, 4) ? "" : ` ${from.slice(0, 4)}`;

  const workouts = stats.workouts.filter((workout) => inPeriod(workout.date));
  const complete = workouts.filter((workout) => workout.complete).length;
  const volume = workouts.reduce((sum, workout) => sum + workout.volumeKg, 0);
  const lifted = workouts.filter((workout) => workout.volumeKg > 0).length;
  const records = stats.records.filter((record) => inPeriod(record.date));

  const weights = weight.entries.filter((entry) => inPeriod(entry.date));
  // The change is measured from the last weighing before the period, or the first one in it.
  const before = weight.entries.filter((entry) => !inPeriod(entry.date));
  const baseline = before.length > 0 ? before[before.length - 1] : weights[0];
  const latest = weights[weights.length - 1];
  const weightChange = latest && latest !== baseline ? latest.weightKg - baseline.weightKg : null;

  // Where the current weight stands against the goal weight from the settings.
  const toGoal = weight.targetKg !== null && weight.currentKg !== null ? weight.targetKg - weight.currentKg : null;
  const goalText = weight.targetKg === null ? ""
    : toGoal === null ? `Cíl ${kg(weight.targetKg)} kg`
    : Math.abs(toGoal) < 0.05 ? `Jsi na cílové váze ${kg(weight.targetKg)} kg`
    : `${kg(Math.abs(toGoal))} kg ${toGoal > 0 ? "pod" : "nad"} cílem ${kg(weight.targetKg)} kg`;

  const exercises = stats.exercises
    .map((exercise) => ({ ...exercise, days: exercise.days.filter((day) => inPeriod(day.date)) }))
    .filter((exercise) => exercise.days.length > 0)
    .sort((a, b) => b.days.length - a.days.length || a.name.localeCompare(b.name, "cs"));
  const exercise = exercises.find((item) => item.exerciseId === exerciseId) ?? exercises[0];
  const weighted = exercise?.days.some((day) => day.topWeightKg > 0) ?? false;
  const unit = weighted ? "kg" : "opak.";
  const progress = (exercise?.days ?? [])
    .map((day) => ({ date: day.date, value: weighted ? day.topWeightKg : day.topReps }))
    .filter((point) => point.value > 0);
  const progressChange = progress.length > 1 ? progress[progress.length - 1].value - progress[0].value : null;
  const bestOneRepMax = Math.max(0, ...(exercise?.days ?? []).map((day) => day.oneRepMaxKg));
  const exerciseVolume = (exercise?.days ?? []).reduce((sum, day) => sum + day.volumeKg, 0);

  // The bests of one exercise on one day together, the newest first.
  const grouped = new Map<string, typeof records>();
  for (const record of records) {
    const key = `${record.date} ${record.exerciseId}`;
    grouped.set(key, [...(grouped.get(key) ?? []), record]);
  }
  const recordRows = [...grouped.values()].reverse();
  const nameOf = (id: number) => stats.exercises.find((item) => item.exerciseId === id)?.name ?? "";

  const summary = [
    [
      "Hmotnost",
      weight.currentKg === null ? "–" : `${kg(weight.currentKg)} kg`,
      weightChange !== null ? `${signed(weightChange)} kg za období` : weight.currentKg === null ? "zatím nezadána" : "zatím bez změny",
      "green",
    ],
    ["Tréninky", String(workouts.length), `z toho ${complete} ${plural(complete, "celý", "celé", "celých")}`, "purple"],
    ["Celkový objem", volumeLabel(volume), lifted ? `Ø ${volumeLabel(volume / lifted)} na trénink` : "ze zapsaných sérií", "orange"],
    ["Osobní rekordy", String(recordRows.length), "za období", "blue"],
  ];

  return (
    <section className="page-content">
      <div className="page-toolbar">
        <div className="segmented" role="group" aria-label="Období statistik">
          {periods.map((option) => (
            <button
              key={option.value}
              type="button"
              aria-pressed={period === option.value}
              className={`${period === option.value ? "selected" : ""} min-h-11! text-sm! text-slate-700! focus-visible:ring-2 focus-visible:ring-violet-600`}
              onClick={() => setPeriod(option.value)}
            >{option.label}</button>
          ))}
        </div>
        <span className="flex min-h-11 items-center gap-2 text-sm text-slate-600">
          <Icon name="calendar" size={16} />{shortDate(from)}{fromYear} – {shortDate(today)} {parse(today).getFullYear()}
        </span>
      </div>

      <div className="stats-summary" aria-live="polite" aria-atomic="true">
        {summary.map(([label, value, detail, tone]) => (
          <article className="stat-card min-w-0" key={label}>
            <span className={`stat-dot ${tone}`} /><p className="pr-3 text-sm! text-slate-600!">{label}</p>
            <strong>{value}</strong><small className="text-sm! text-slate-600!">{detail}</small>
          </article>
        ))}
      </div>

      <div className="charts-grid">
        <article className="panel chart-card min-w-0">
          <div className="panel-heading flex-wrap">
            <div>
              <span className="section-label">VÝVOJ HMOTNOSTI</span><h2>{weight.currentKg === null ? "–" : `${kg(weight.currentKg)} kg`}</h2>
              {goalText && <p className="text-sm text-slate-600">{goalText}</p>}
            </div>
            <form className="weight-form" onSubmit={saveWeight}>
              <input
                aria-label="Dnešní hmotnost v kg"
                max="300"
                min="30"
                onChange={(event) => { setInput(event.target.value); setWeightMessage(""); }}
                placeholder="kg"
                required
                step="0.1"
                type="number"
                value={input}
              />
              <Button className="accent-button" disabled={saving} type="submit">{saving ? "Ukládám…" : "Zapsat váhu"}</Button>
            </form>
          </div>
          <p className="mt-2 text-sm text-slate-600" role="status">{weightMessage}</p>
          {weights.length > 0
            ? <LineChart from={from} goal={weight.targetKg} points={weights.map((entry) => ({ date: entry.date, value: entry.weightKg }))} title="Hmotnost" to={end} unit="kg" />
            : <p className="plot-empty">{weight.entries.length > 0 ? "Za toto období není zapsaná žádná váha." : "Zapiš svou váhu a tady uvidíš, jak se vyvíjí."}</p>}
        </article>
        <article className="panel consistency-card min-w-0">
          <span className="section-label">TRÉNINKY</span><h2>{period === 12 ? "Po měsících" : "Po týdnech"}</h2>
          <ColumnChart columns={workoutColumns(workouts.map((workout) => workout.date), from, today, period === 12)} title="Počet tréninků" />
        </article>
      </div>

      <div className="bottom-stats">
        <article className="panel strength-card min-w-0">
          <div className="panel-heading flex-wrap">
            <div className="min-w-0">
              <span className="section-label">SÍLOVÝ PROGRES</span>
              {exercise ? (
                <select aria-label="Cvik" className="exercise-select" onChange={(event) => setExerciseId(Number(event.target.value))} value={exercise.exerciseId}>
                  {exercises.map((item) => <option key={item.exerciseId} value={item.exerciseId}>{item.name}</option>)}
                </select>
              ) : <h2>Žádné série</h2>}
            </div>
            {progressChange !== null && (
              <strong className={progressChange > 0 ? "" : "text-slate-600!"}>{signed(progressChange)} {unit}</strong>
            )}
          </div>
          {exercise ? <>
            <LineChart from={from} key={exercise.exerciseId} points={progress} title={exercise.name} to={end} unit={unit} />
            <p className="mt-3 text-sm text-slate-600">
              {weighted
                ? `Nejtěžší váha každého dne. Nejlepší odhad 1RM ${kg(bestOneRepMax)} kg, objem za období ${volumeLabel(exerciseVolume)}.`
                : "Nejvíc opakování s vlastní vahou každého dne."}
            </p>
          </> : <p className="plot-empty">Za toto období nejsou zapsané žádné série. Zapíšeš je u cviku tlačítkem „Zapsat série“.</p>}
        </article>
        <article className="panel records-card min-w-0">
          <span className="section-label">OSOBNÍ REKORDY ZA OBDOBÍ</span>
          <h2>{recordRows.length > 0 ? "Nová maxima" : "Zatím žádné"}</h2>
          {recordRows.length === 0 && <p className="text-sm text-slate-600">Rekord vznikne, když v zapsaných sériích překonáš své dřívější maximum.</p>}
          {recordRows.slice(0, SHOWN_RECORDS).map((bests) => (
            <div className="record" key={`${bests[0].date} ${bests[0].exerciseId}`}>
              <span className="metric-icon purple"><Icon name="sparkles" /></span>
              <div className="min-w-0 py-2">
                <strong className="text-sm!">{nameOf(bests[0].exerciseId)}</strong>
                <small className="text-xs! text-slate-600!">{historyDate(bests[0].date)}</small>
                <span className="record-bests">{bests.map((best) => <span className="best-chip" key={best.type}>{bestLabel(best)}</span>)}</span>
              </div>
            </div>
          ))}
          {recordRows.length > SHOWN_RECORDS && <p className="mt-3 text-sm text-slate-600">A další starší: {recordRows.length - SHOWN_RECORDS}.</p>}
        </article>
      </div>
    </section>
  );
}
