import { useEffect, useState } from "react";
import { getGoals, type CreatePlanRequest, type ExerciseKind, type PlanExercise, type Prescription, type WorkoutRequest } from "./api";
import { GoalsFields, defaultGoals, toDraft, toSettings, type GoalsDraft } from "./goals";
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

/** Generates a plan from the chosen settings (prefilled from the profile) or creates an empty one. */
export function NewPlanModal({
  token,
  replacing,
  busy,
  error,
  onSubmit,
  onCancel,
}: Busy & { token: string; replacing: boolean; onSubmit: (request: CreatePlanRequest) => void; onCancel: () => void }) {
  const [empty, setEmpty] = useState(false);
  const [draft, setDraft] = useState<GoalsDraft | null>(null);

  useEffect(() => {
    let cancelled = false;
    getGoals(token)
      .then((goals) => { if (!cancelled) setDraft(toDraft(goals)); })
      .catch(() => { if (!cancelled) setDraft(defaultGoals); });
    return () => {
      cancelled = true;
    };
  }, [token]);

  return (
    <Dialog
      eyebrow="NOVÝ PLÁN"
      title="Vytvořit plán"
      description={replacing ? "Nový plán nahradí ten současný. Současný zmizí z přehledu, jeho data zůstanou uložená." : undefined}
      wide
      error={error}
      onCancel={onCancel}
      onSubmit={() => onSubmit({ empty, settings: empty || !draft ? null : toSettings(draft) })}
      actions={<>
        <Button className="outline-small" onClick={onCancel}>Zrušit</Button>
        <Button className="accent-button" type="submit" disabled={busy || (!empty && !draft)}><Icon name="sparkles" size={16} /> {busy ? "Vytvářím…" : "Vytvořit plán"}</Button>
      </>}
    >
      <div className="segmented modal-segmented">
        <Button className={!empty ? "selected" : ""} onClick={() => setEmpty(false)}>Vygenerovat podle nastavení</Button>
        <Button className={empty ? "selected" : ""} onClick={() => setEmpty(true)}>Prázdný plán</Button>
      </div>
      {empty ? (
        <p className="modal-description">Prázdný plán nemá žádné tréninky. Trénink i cviky si přidáš sám.</p>
      ) : draft ? (
        <GoalsFields draft={draft} onChange={(patch) => setDraft({ ...draft, ...patch })} showWeight={false} />
      ) : (
        <p className="modal-description" role="status">Načítám nastavení…</p>
      )}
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
