import { Fragment, useEffect, useRef, useState } from "react";
import {
  getGoals,
  getLastSets,
  getLibrary,
  removeFromLibrary,
  type CreatePlanRequest,
  type Effort,
  type ExerciseKind,
  type LastSets,
  type Library,
  type LoggedSet,
  type PlanExercise,
  type PlanSummary,
  type Prescription,
  type PreviousPlan,
  type SetInput,
  type WorkoutRequest,
} from "./api";
import { GoalsFields, defaultGoals, goalLabels, toDraft, toSettings, type GoalsDraft } from "./goals";
import { EffortButtons, formatSets, kg, suggestionReason } from "./sets";
import { Button, Icon } from "./ui";

type Busy = { busy: boolean; error: string };

function Dialog({
  eyebrow,
  title,
  description,
  wide = false,
  error,
  onCancel,
  onSubmit,
  actions,
  children,
}: {
  eyebrow: string;
  title: string;
  description?: string;
  wide?: boolean;
  error: string;
  onCancel: () => void;
  onSubmit: () => void;
  actions: React.ReactNode;
  children?: React.ReactNode;
}) {
  useEffect(() => {
    const close = (event: KeyboardEvent) => {
      if (event.key === "Escape") onCancel();
    };
    window.addEventListener("keydown", close);
    return () => window.removeEventListener("keydown", close);
  }, [onCancel]);

  return (
    <div className="modal-overlay" onClick={onCancel}>
      <form
        className={`workout-modal ${wide ? "wide" : ""}`}
        onClick={(event) => event.stopPropagation()}
        onSubmit={(event) => { event.preventDefault(); onSubmit(); }}
      >
        <div className="modal-head"><div><span className="section-label">{eyebrow}</span><h2>{title}</h2></div><Button className="close-button" onClick={onCancel}>×</Button></div>
        {description && <p className="modal-description">{description}</p>}
        {children}
        {error && <p className="modal-error" role="alert">{error}</p>}
        <div className="modal-actions">{actions}</div>
      </form>
    </div>
  );
}

export function ConfirmModal({
  title,
  message,
  confirmLabel,
  busy,
  error,
  onConfirm,
  onCancel,
}: Busy & { title: string; message: string; confirmLabel: string; onConfirm: () => void; onCancel: () => void }) {
  return (
    <Dialog
      eyebrow="POTVRZENÍ"
      title={title}
      description={message}
      error={error}
      onCancel={onCancel}
      onSubmit={onConfirm}
      actions={<>
        <Button className="outline-small" onClick={onCancel}>Zrušit</Button>
        <Button className="accent-button danger-solid" type="submit" disabled={busy}>{busy ? "Mažu…" : confirmLabel}</Button>
      </>}
    />
  );
}

type Source = "generate" | "empty" | "saved" | "history";
type Pick = { plan: number } | { week: string };

/** "1. 12." for a date (YYYY-MM-DD) or a moment. */
function shortDate(value: string): string {
  const date = new Date(value.length === 10 ? `${value}T00:00:00` : value);
  return date.toLocaleDateString("cs-CZ", { day: "numeric", month: "numeric" });
}

function workoutsLabel(count: number): string {
  return `${count} ${count === 1 ? "trénink" : count >= 2 && count <= 4 ? "tréninky" : "tréninků"}`;
}

/** The name of a saved plan, otherwise what the plan was made for. */
function planLabel(plan: PlanSummary): string {
  if (plan.name) return plan.name;
  return plan.goal && plan.daysPerWeek ? `${goalLabels[plan.goal]} · ${plan.daysPerWeek}× týdně` : "Vlastní plán";
}

function planLines(plan: PlanSummary, saved: boolean): string[] {
  const dates = saved ? [`uloženo ${shortDate(plan.createdAt)}`] : [`od ${shortDate(plan.createdAt)}`];
  if (!saved && plan.endedAt) dates.push(`do ${shortDate(plan.endedAt)}`);
  if (!saved && plan.workoutsDone > 0) dates.push(`odcvičeno ${plan.workoutsDone}×`);
  return [plan.workoutTitles.join(" · ") || "Bez tréninků", dates.join(" ")];
}

function weekLabel(weekStart: string): string {
  const end = new Date(`${weekStart}T00:00:00`);
  end.setDate(end.getDate() + 6);
  return `Týden ${shortDate(weekStart)} – ${end.toLocaleDateString("cs-CZ", { day: "numeric", month: "numeric" })}`;
}

function PlanChoice({
  selected,
  label,
  lines,
  onPick,
  onRemove,
}: {
  selected: boolean;
  label: string;
  lines: string[];
  onPick: () => void;
  onRemove?: () => void;
}) {
  return (
    <div className="plan-pick">
      <label className={`choice-card relative focus-within:ring-2 focus-within:ring-violet-500 ${selected ? "selected" : ""}`}>
        <input checked={selected} name="plan-pick" onChange={onPick} type="radio" />
        <span className="choice-check">{selected && <Icon name="check" size={13} />}</span>
        <span><strong>{label}</strong>{lines.map((line, index) => <small key={index}>{line}</small>)}</span>
      </label>
      {onRemove && <button className="row-action danger" onClick={onRemove} type="button">Odstranit</button>}
    </div>
  );
}

const previousHints: Record<PreviousPlan, string> = {
  FINISH: "Plán skončí a zůstane v historii, odkud ho půjde znovu vybrat (pokud jsi podle něj cvičil).",
  SAVE: "Plán skončí a jeho kopie se uloží mezi uložené plány.",
  DELETE: "Plán se smaže a už ho nepůjde znovu vybrat. Co jsi odcvičil, zůstane v historii.",
};

/**
 * Starts a new plan: generated from the chosen settings (prefilled from the profile), empty, a copy of a saved plan,
 * or made from the history (a followed plan or a past week). When there is a plan already, the dialog also asks what
 * becomes of it.
 */
export function NewPlanModal({
  token,
  replacing,
  currentName,
  busy,
  error,
  onSubmit,
  onCancel,
}: Busy & { token: string; replacing: boolean; currentName: string; onSubmit: (request: CreatePlanRequest) => void; onCancel: () => void }) {
  const [source, setSource] = useState<Source>("generate");
  const [draft, setDraft] = useState<GoalsDraft | null>(null);
  const [library, setLibrary] = useState<Library | null>(null);
  const [libraryError, setLibraryError] = useState("");
  const [pick, setPick] = useState<Pick | null>(null);
  const [previous, setPrevious] = useState<PreviousPlan>("FINISH");
  const [savedName, setSavedName] = useState(currentName);

  useEffect(() => {
    let cancelled = false;
    getGoals(token)
      .then((goals) => { if (!cancelled) setDraft(toDraft(goals)); })
      .catch(() => { if (!cancelled) setDraft(defaultGoals); });
    getLibrary(token)
      .then((loaded) => { if (!cancelled) setLibrary(loaded); })
      .catch(() => { if (!cancelled) setLibraryError("Uložené plány a historii se nepodařilo načíst."); });
    return () => {
      cancelled = true;
    };
  }, [token]);

  function choose(next: Source) {
    setSource(next);
    setPick(null);
  }

  async function remove(planId: number) {
    try {
      await removeFromLibrary(token, planId);
    } catch {
      setLibraryError("Plán se nepodařilo odstranit.");
      return;
    }
    setLibraryError("");
    setLibrary((current) => current && {
      ...current,
      saved: current.saved.filter((plan) => plan.id !== planId),
      finished: current.finished.filter((plan) => plan.id !== planId),
    });
    setPick((current) => (current && "plan" in current && current.plan === planId ? null : current));
  }

  const ready = source === "generate" ? draft !== null : source === "empty" || pick !== null;

  function submit() {
    const how = replacing ? { previous, savedName: previous === "SAVE" ? savedName.trim() || null : null } : {};
    if (source === "generate") onSubmit({ empty: false, settings: draft ? toSettings(draft) : null, ...how });
    else if (source === "empty") onSubmit({ empty: true, settings: null, ...how });
    else if (pick && "plan" in pick) onSubmit({ empty: false, settings: null, fromPlanId: pick.plan, ...how });
    else if (pick) onSubmit({ empty: false, settings: null, fromWeek: pick.week, ...how });
  }

  const wrap = "[&_strong]:text-sm! [&_small]:text-xs!";
  const loading = !library && !libraryError;
  return (
    <Dialog
      eyebrow="NOVÝ PLÁN"
      title="Vytvořit plán"
      description={replacing ? "Nový plán nahradí ten současný. Dole vybereš, co se s ním stane." : undefined}
      wide
      error={error}
      onCancel={onCancel}
      onSubmit={submit}
      actions={<>
        <Button className="outline-small" onClick={onCancel}>Zrušit</Button>
        <Button className="accent-button" type="submit" disabled={busy || !ready}><Icon name="sparkles" size={16} /> {busy ? "Vytvářím…" : "Vytvořit plán"}</Button>
      </>}
    >
      <div className="segmented modal-segmented">
        <Button className={source === "generate" ? "selected" : ""} onClick={() => choose("generate")}>Vygenerovat</Button>
        <Button className={source === "empty" ? "selected" : ""} onClick={() => choose("empty")}>Prázdný plán</Button>
        <Button className={source === "saved" ? "selected" : ""} onClick={() => choose("saved")}>Z uložených</Button>
        <Button className={source === "history" ? "selected" : ""} onClick={() => choose("history")}>Z historie</Button>
      </div>
      {source === "generate" && (draft ? (
        <GoalsFields draft={draft} onChange={(patch) => setDraft({ ...draft, ...patch })} showWeight={false} />
      ) : (
        <p className="modal-description" role="status">Načítám nastavení…</p>
      ))}
      {source === "empty" && <p className="modal-description">Prázdný plán nemá žádné tréninky. Trénink i cviky si přidáš sám.</p>}
      {source === "saved" && (
        <div className={`plan-pick-list ${wrap}`}>
          {libraryError && <p className="modal-error" role="alert">{libraryError}</p>}
          {loading && <p className="modal-description" role="status">Načítám…</p>}
          {library && library.saved.length === 0 && <p className="modal-description">Zatím nemáš žádný uložený plán. Aktuální plán si uložíš tlačítkem „Uložit na později“.</p>}
          {library?.saved.map((plan) => (
            <PlanChoice key={plan.id} label={planLabel(plan)} lines={planLines(plan, true)} onPick={() => setPick({ plan: plan.id })}
              onRemove={() => void remove(plan.id)} selected={pick !== null && "plan" in pick && pick.plan === plan.id} />
          ))}
        </div>
      )}
      {source === "history" && (
        <div className={wrap}>
          {libraryError && <p className="modal-error" role="alert">{libraryError}</p>}
          {loading && <p className="modal-description" role="status">Načítám…</p>}
          {library && (
            <>
              <h3 className="plan-pick-heading">Dokončené plány</h3>
              <div className="plan-pick-list">
                {library.finished.length === 0 && <p className="modal-description">Plán se tu objeví, jakmile podle něj odcvičíš aspoň jeden trénink a pak ho nahradíš jiným.</p>}
                {library.finished.map((plan) => (
                  <PlanChoice key={plan.id} label={planLabel(plan)} lines={planLines(plan, false)} onPick={() => setPick({ plan: plan.id })}
                    onRemove={() => void remove(plan.id)} selected={pick !== null && "plan" in pick && pick.plan === plan.id} />
                ))}
              </div>
              <h3 className="plan-pick-heading">Odcvičené týdny</h3>
              <div className="plan-pick-list">
                {library.weeks.length === 0 && <p className="modal-description">Týden se tu objeví, jakmile v něm odškrtneš první trénink.</p>}
                {library.weeks.map((week) => (
                  <PlanChoice key={week.weekStart} label={weekLabel(week.weekStart)} lines={[week.titles.join(" · "), workoutsLabel(week.workouts)]}
                    onPick={() => setPick({ week: week.weekStart })} selected={pick !== null && "week" in pick && pick.week === week.weekStart} />
                ))}
              </div>
            </>
          )}
        </div>
      )}
      {replacing && (
        <div className="plan-previous">
          <span className="section-label">DOSAVADNÍ PLÁN</span>
          <div className="segmented modal-segmented">
            <Button className={previous === "FINISH" ? "selected" : ""} onClick={() => setPrevious("FINISH")}>Dokončit</Button>
            <Button className={previous === "SAVE" ? "selected" : ""} onClick={() => setPrevious("SAVE")}>Uložit na později</Button>
            <Button className={previous === "DELETE" ? "selected" : ""} onClick={() => setPrevious("DELETE")}>Smazat</Button>
          </div>
          <p className="modal-description">{previousHints[previous]}</p>
          {previous === "SAVE" && (
            <label className="modal-field"><span>Název uloženého plánu</span><input maxLength={100} onChange={(event) => setSavedName(event.target.value)} placeholder="Nepovinné" value={savedName} /></label>
          )}
        </div>
      )}
    </Dialog>
  );
}

/** Saves a copy of the current plan for later, under a name. */
export function SavePlanModal({
  defaultName,
  busy,
  error,
  onSubmit,
  onCancel,
}: Busy & { defaultName: string; onSubmit: (name: string | null) => void; onCancel: () => void }) {
  const [name, setName] = useState(defaultName);
  return (
    <Dialog
      eyebrow="ULOŽIT PLÁN"
      title="Uložit na později"
      description="Uložíš si kopii plánu a později ji najdeš v „Vytvořit plán“ → „Z uložených“. Aktuální plán se tím nijak nezmění."
      error={error}
      onCancel={onCancel}
      onSubmit={() => onSubmit(name.trim() || null)}
      actions={<>
        <Button className="outline-small" onClick={onCancel}>Zrušit</Button>
        <Button className="accent-button" type="submit" disabled={busy}>{busy ? "Ukládám…" : "Uložit plán"}</Button>
      </>}
    >
      <label className="modal-field"><span>Název</span><input autoFocus maxLength={100} onChange={(event) => setName(event.target.value)} value={name} /></label>
    </Dialog>
  );
}

/** Creates a workout, or edits the name, day and focus of an existing one. */
export function WorkoutModal({
  initial,
  days,
  takenDays,
  defaultWeekday,
  busy,
  error,
  onSubmit,
  onCancel,
}: Busy & {
  initial: { name: string; weekday: number; focus: string } | null;
  days: string[];
  /** Weekdays (1 = Monday) that already have another workout: one workout per day. */
  takenDays: number[];
  defaultWeekday: number;
  onSubmit: (request: WorkoutRequest) => void;
  onCancel: () => void;
}) {
  const [name, setName] = useState(initial?.name ?? "");
  const [weekday, setWeekday] = useState(initial?.weekday ?? defaultWeekday);
  const [focus, setFocus] = useState(initial?.focus ?? "");
  return (
    <Dialog
      eyebrow={initial ? "TRÉNINK" : "VLASTNÍ TRÉNINK"}
      title={initial ? "Upravit trénink" : "Nový trénink"}
      description={initial ? undefined : "Pojmenuj trénink a vyber den. Na jeden den může být jeden trénink, cviky přidáš v jeho detailu."}
      error={error}
      onCancel={onCancel}
      onSubmit={() => onSubmit({ name, weekday, focus: focus.trim() || null })}
      actions={<>
        <Button className="outline-small" onClick={onCancel}>Zrušit</Button>
        <Button className="accent-button" type="submit" disabled={busy || !name.trim()}>{initial ? "Uložit" : <><Icon name="plus" size={16} /> Vytvořit trénink</>}</Button>
      </>}
    >
      <label className="modal-field"><span>Název tréninku</span><input autoFocus maxLength={100} onChange={(event) => setName(event.target.value)} placeholder="Např. Full body" required value={name} /></label>
      <div className="modal-field-row">
        <label className="modal-field"><span>Den</span><select onChange={(event) => setWeekday(Number(event.target.value))} value={weekday}>{days.map((day, index) => <option disabled={takenDays.includes(index + 1)} key={day} value={index + 1}>{day}{takenDays.includes(index + 1) ? " (obsazeno)" : ""}</option>)}</select></label>
        <label className="modal-field"><span>Zaměření (nepovinné)</span><input maxLength={200} onChange={(event) => setFocus(event.target.value)} placeholder="Síla, kondice…" value={focus} /></label>
      </div>
    </Dialog>
  );
}

const kindLabels: Record<ExerciseKind, string> = {
  REPS: "Série a opakování",
  TIMED: "Série na čas",
  CARDIO: "Kardio",
};

export function kindOf(item: PlanExercise): ExerciseKind {
  return item.role === "TIMED" ? "TIMED" : item.role === "CARDIO" ? "CARDIO" : "REPS";
}

/** Adds an exercise to a workout (item null) or changes the sets, reps, rest or duration of an item. */
export function ExerciseModal({
  exerciseName,
  item,
  busy,
  error,
  onSubmit,
  onCancel,
}: Busy & {
  exerciseName: string;
  item: PlanExercise | null;
  onSubmit: (kind: ExerciseKind, prescription: Prescription) => void;
  onCancel: () => void;
}) {
  const [kind, setKind] = useState<ExerciseKind>(item ? kindOf(item) : "REPS");
  const [sets, setSets] = useState(String(item?.sets ?? 3));
  const [repsMin, setRepsMin] = useState(String(item?.repsMin ?? 8));
  const [repsMax, setRepsMax] = useState(String(item?.repsMax ?? 12));
  const [rest, setRest] = useState(String(item ? item.restSeconds : 90));
  const [seconds, setSeconds] = useState(String(item?.role === "TIMED" && item.durationSeconds ? item.durationSeconds : 30));
  const [minutes, setMinutes] = useState(String(item?.role === "CARDIO" && item.durationSeconds ? Math.round(item.durationSeconds / 60) : 10));

  const number = (value: string) => (value.trim() === "" ? null : Number(value));

  function chooseKind(next: ExerciseKind) {
    setKind(next);
    setRest(next === "TIMED" ? "45" : "90");
  }

  function submit() {
    if (kind === "REPS") {
      onSubmit(kind, { sets: number(sets), repsMin: number(repsMin), repsMax: number(repsMax), restSeconds: number(rest), durationSeconds: null });
    } else if (kind === "TIMED") {
      onSubmit(kind, { sets: number(sets), repsMin: null, repsMax: null, restSeconds: number(rest), durationSeconds: number(seconds) });
    } else {
      const total = number(minutes);
      onSubmit(kind, { sets: null, repsMin: null, repsMax: null, restSeconds: null, durationSeconds: total === null ? null : total * 60 });
    }
  }

  return (
    <Dialog
      eyebrow={item ? "ÚPRAVA CVIKU" : "PŘIDAT CVIK"}
      title={exerciseName}
      error={error}
      onCancel={onCancel}
      onSubmit={submit}
      actions={<>
        <Button className="outline-small" onClick={onCancel}>Zrušit</Button>
        <Button className="accent-button" type="submit" disabled={busy}>{busy ? "Ukládám…" : item ? "Uložit" : <><Icon name="plus" size={16} /> Přidat do tréninku</>}</Button>
      </>}
    >
      {!item && (
        <div className="segmented modal-segmented">
          {(Object.keys(kindLabels) as ExerciseKind[]).map((value) => (
            <Button className={kind === value ? "selected" : ""} key={value} onClick={() => chooseKind(value)}>{kindLabels[value]}</Button>
          ))}
        </div>
      )}
      {kind === "REPS" && (
        <div className="modal-grid">
          <label className="modal-field"><span>Série</span><input max={10} min={1} onChange={(event) => setSets(event.target.value)} required type="number" value={sets} /></label>
          <label className="modal-field"><span>Opakování od</span><input max={100} min={1} onChange={(event) => setRepsMin(event.target.value)} required type="number" value={repsMin} /></label>
          <label className="modal-field"><span>Opakování do</span><input max={100} min={1} onChange={(event) => setRepsMax(event.target.value)} required type="number" value={repsMax} /></label>
          <label className="modal-field"><span>Pauza (s)</span><input max={600} min={0} onChange={(event) => setRest(event.target.value)} type="number" value={rest} /></label>
        </div>
      )}
      {kind === "TIMED" && (
        <div className="modal-grid">
          <label className="modal-field"><span>Série</span><input max={10} min={1} onChange={(event) => setSets(event.target.value)} required type="number" value={sets} /></label>
          <label className="modal-field"><span>Délka série (s)</span><input max={600} min={5} onChange={(event) => setSeconds(event.target.value)} required type="number" value={seconds} /></label>
          <label className="modal-field"><span>Pauza (s)</span><input max={600} min={0} onChange={(event) => setRest(event.target.value)} type="number" value={rest} /></label>
        </div>
      )}
      {kind === "CARDIO" && (
        <div className="modal-grid">
          <label className="modal-field"><span>Délka (min)</span><input max={180} min={1} onChange={(event) => setMinutes(event.target.value)} required type="number" value={minutes} /></label>
        </div>
      )}
    </Dialog>
  );
}

type SetRow = { reps: string; weight: string };

const rowsOf = (sets: { reps: number; weightKg: number | null }[]): SetRow[] =>
  sets.map((set) => ({ reps: String(set.reps), weight: set.weightKg == null ? "" : String(set.weightKg).replace(".", ",") }));

const emptyRows = (count: number): SetRow[] => Array.from({ length: count }, () => ({ reps: "", weight: "" }));

/**
 * Logs the sets of an exercise: the reps and weight of each, and optionally how hard it was. The fields hold only what
 * was done: what was logged here, otherwise nothing, with the suggestion made from the last times (or the plan) as a
 * grey hint. Saving also ticks the exercise off. With sets already logged the window is for correcting them and shows
 * nothing about other days.
 */
export function SetsModal({
  token,
  exerciseId,
  date,
  exerciseName,
  prescription,
  plannedSets,
  plannedReps,
  plannedRepsMax,
  current,
  currentEffort,
  error,
  onSubmit,
  onCancel,
}: {
  token: string;
  exerciseId: number;
  date: string;
  exerciseName: string;
  prescription: string;
  plannedSets: number;
  plannedReps: number;
  plannedRepsMax: number;
  current: LoggedSet[];
  currentEffort: Effort | null;
  error: string;
  onSubmit: (sets: SetInput[], effort: Effort | null) => Promise<void>;
  onCancel: () => void;
}) {
  const editing = current.length > 0;
  const [rows, setRows] = useState<SetRow[]>(() => (editing ? rowsOf(current) : emptyRows(plannedSets)));
  const [effort, setEffort] = useState<Effort | null>(currentEffort);
  const [last, setLast] = useState<LastSets | null>(null);
  const [problem, setProblem] = useState("");
  const [saving, setSaving] = useState(false);
  const edited = useRef(editing);
  // What to aim for, only when nothing is logged yet. Rows past it aim for the same as its last set.
  const suggestion = last?.suggestion;
  const targetOf = (index: number) => suggestion?.sets[index] ?? suggestion?.sets.at(-1);
  const repsRange = plannedReps === plannedRepsMax ? String(plannedReps) : `${plannedReps}–${plannedRepsMax}`;

  useEffect(() => {
    if (editing) return;
    let cancelled = false;
    getLastSets(token, exerciseId, date, { sets: plannedSets, repsMin: plannedReps, repsMax: plannedRepsMax })
      .then((loaded) => {
        if (cancelled) return;
        setLast(loaded);
        if (!edited.current && loaded.suggestion) setRows(emptyRows(loaded.suggestion.sets.length));
      })
      .catch(() => {
        // without the last time the hints come from the plan
      });
    return () => {
      cancelled = true;
    };
  }, [editing, token, exerciseId, date, plannedSets, plannedReps, plannedRepsMax]);

  function change(next: SetRow[]) {
    edited.current = true;
    setRows(next);
    setProblem("");
  }

  const update = (index: number, patch: Partial<SetRow>) =>
    change(rows.map((row, position) => (position === index ? { ...row, ...patch } : row)));

  async function submit(sets: SetInput[]) {
    setSaving(true);
    try {
      await onSubmit(sets, effort);
    } finally {
      setSaving(false);
    }
  }

  function save() {
    const parsed: SetInput[] = [];
    for (const [index, row] of rows.entries()) {
      const text = row.weight.trim().replace(",", ".");
      if (row.reps === "" && text === "") continue; // an empty row is a set that was not done
      const reps = Number(row.reps);
      const weight = text === "" ? null : Number(text);
      if (!Number.isInteger(reps) || reps < 1 || reps > 100) {
        setProblem(`Série ${index + 1}: opakování musí být 1 až 100.`);
        return;
      }
      if (weight !== null && (!Number.isFinite(weight) || weight < 0 || weight > 1000)) {
        setProblem(`Série ${index + 1}: váha musí být 0 až 1000 kg.`);
        return;
      }
      // A grey hint is not a value: without this a forgotten weight would be saved as body weight.
      if (weight === null && targetOf(index)?.weightKg) {
        setProblem(`Série ${index + 1}: doplň váhu (0 = vlastní váha).`);
        return;
      }
      parsed.push({ reps, weightKg: weight });
    }
    if (parsed.length === 0) {
      setProblem(editing ? "Nic není vyplněné. Ke smazání slouží „Smazat série“." : "Zapiš aspoň jednu sérii.");
      return;
    }
    void submit(parsed);
  }

  return (
    <Dialog
      eyebrow={editing ? "UPRAVIT SÉRIE" : "ZAPSAT SÉRIE"}
      title={exerciseName}
      description={editing
        // A non-breaking space keeps the day and month of the date on one line.
        ? `Plán: ${prescription}. Tohle máš zapsáno za ${shortDate(date).replace(" ", " ")} Přepiš, co nesedí.`
        : `Plán: ${prescription}. Zapiš, co bylo opravdu odcvičeno. Zápis odškrtne i celý cvik.`}
      error={problem || error}
      onCancel={onCancel}
      onSubmit={save}
      actions={<>
        {editing && <Button className="outline-small danger sets-delete" disabled={saving} onClick={() => void submit([])}>Smazat série</Button>}
        <Button className="outline-small" onClick={onCancel}>Zrušit</Button>
        <Button className="accent-button" type="submit" disabled={saving}>{saving ? "Ukládám…" : editing ? "Uložit změny" : "Uložit série"}</Button>
      </>}
    >
      {suggestion && (
        <p className="sets-hint">
          <strong>Doporučení:</strong> {suggestionReason(suggestion, plannedRepsMax)}{" "}
          <button className="row-action" onClick={() => change(rowsOf(suggestion.sets))} type="button">Vyplnit doporučení</button>
        </p>
      )}
      {last && last.date && last.sets.length > 0 && (
        <p className="sets-hint">
          Naposledy ({shortDate(last.date)}): {formatSets(last.sets)}{" "}
          <button className="row-action" onClick={() => change(rowsOf(last.sets))} type="button">Převzít</button>
        </p>
      )}
      <div className="sets-grid">
        <span />
        <span className="sets-head">Opakování</span>
        <span className="sets-head">Váha (kg)</span>
        {rows.map((row, index) => {
          const target = targetOf(index);
          return (
            <Fragment key={index}>
              <span className="sets-label">Série {index + 1}</span>
              <label className="modal-field"><input aria-label={`Série ${index + 1}: opakování`} inputMode="numeric" max={100} min={1} onChange={(event) => update(index, { reps: event.target.value })} placeholder={`cíl ${target?.reps ?? repsRange}`} type="number" value={row.reps} /></label>
              <label className="modal-field"><input aria-label={`Série ${index + 1}: váha v kg`} inputMode="decimal" onChange={(event) => update(index, { weight: event.target.value })} placeholder={target?.weightKg ? `cíl ${kg(target.weightKg)}` : "vlastní váha"} value={row.weight} /></label>
            </Fragment>
          );
        })}
      </div>
      <div className="sets-actions">
        <button className="row-action" disabled={rows.length >= 20} onClick={() => change([...rows, rows.at(-1) ?? { reps: "", weight: "" }])} type="button">+ Přidat sérii</button>
        {rows.length > 1 && <button className="row-action danger" onClick={() => change(rows.slice(0, -1))} type="button">Odebrat poslední</button>}
      </div>
      <p className="sets-hint"><strong>Jak těžké to bylo?</strong> Nemusíš odpovídat. Podle toho se nastaví cíl na příště.</p>
      <EffortButtons effort={effort} onChange={setEffort} />
    </Dialog>
  );
}
