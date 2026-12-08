import type { Effort, LoadSuggestion, LoggedSet, PersonalBest, TimedTarget } from "./api";
import { Icon } from "./ui";

const effortOptions: [Effort, string][] = [["EASY", "Lehké"], ["OK", "Akorát"], ["HARD", "Těžké"], ["TOO_HARD", "Moc těžké"]];

/** How hard an exercise was; clicking the chosen answer again takes it back. */
export function EffortButtons({ effort, disabled = false, onChange }: {
  effort: Effort | null;
  disabled?: boolean;
  onChange: (effort: Effort | null) => void;
}) {
  return (
    <div aria-label="Jak těžké to bylo?" className="segmented effort-segmented" role="group">
      {effortOptions.map(([value, label]) => (
        <button aria-pressed={effort === value} className={effort === value ? "selected" : ""} disabled={disabled} key={value} onClick={() => onChange(effort === value ? null : value)} type="button">{label}</button>
      ))}
    </div>
  );
}

const lastTimeReasons: Record<Effort, string> = {
  EASY: "minule to bylo lehké",
  OK: "minule to bylo akorát",
  HARD: "minule to bylo těžké",
  TOO_HARD: "minule to bylo moc těžké",
};

/** Why a timed exercise has another time than in the plan. */
export function TimedTargetInfo({ target }: { target: TimedTarget }) {
  const reason = target.lastEffort ? lastTimeReasons[target.lastEffort] : "podle minulého tréninku";
  return <small className="next-target"><b>Upravený čas:</b> {reason}, v plánu je {target.plannedSeconds} s.</small>;
}

/** Under a ticked timed exercise: how hard it was, and the time per set that follows for the next time. */
export function TimedRating({ sets, seconds, nextSeconds, effort, disabled, onRate }: {
  sets: number;
  seconds: number;
  nextSeconds: number;
  effort: Effort | null;
  disabled: boolean;
  onRate: (effort: Effort | null) => void;
}) {
  const difference = nextSeconds - seconds;
  const change = difference === 0 ? "stejně" : difference > 0 ? `+${difference} s` : `−${-difference} s`;
  return (
    <div className="timed-rating">
      <small className="next-target">Jak těžké to bylo? Podle toho se nastaví čas na příště.</small>
      <EffortButtons disabled={disabled} effort={effort} onChange={onRate} />
      <small className="next-target"><b>Příště:</b> {sets} × {nextSeconds} s ({change})</small>
    </div>
  );
}

/** 62,5 for 62.5, without trailing zeros. */
export function kg(value: number): string {
  return value.toLocaleString("cs-CZ", { maximumFractionDigits: 2 });
}

/** A change of kilograms with its sign: "+0,6", "−0,6", "±0". */
export function signed(value: number): string {
  return (value > 0 ? "+" : value < 0 ? "−" : "±") + kg(Math.abs(value));
}

/** "8 × 60 kg · 8 × 62,5 kg"; a set without weight is just "12 ×". */
export function formatSets(sets: { reps: number; weightKg: number | null }[]): string {
  return sets.map((set) => (set.weightKg ? `${set.reps} × ${kg(set.weightKg)} kg` : `${set.reps} ×`)).join(" · ");
}

/** Why the sets of the suggestion are what they are. repsMax is the top of the planned range. */
export function suggestionReason(suggestion: LoadSuggestion, repsMax: number): string {
  const step = kg(suggestion.stepKg ?? 0);
  const bodyWeight = suggestion.sets.every((set) => !set.weightKg);
  switch (suggestion.change) {
    case "INCREASE":
      return `minule všechny série na horní hranici, přidej ${step} kg.`;
    case "MORE_REPS":
      return bodyWeight ? "přidej po jednom opakování." : `stejná váha, přidej opakování (cíl ${repsMax} ve všech sériích).`;
    case "ALL_SETS":
      return "stejná váha, tentokrát ve všech plánovaných sériích.";
    case "RETRY":
      return `minule pod minimem opakování, zkus to ${bodyWeight ? "" : "se stejnou váhou "}znovu.`;
    case "DECREASE":
      return `dvakrát po sobě pod minimem, uber ${step} kg.`;
    case "EASY":
      return `minule to bylo lehké, přidej ${bodyWeight ? "dvě opakování" : `${step} kg`}.`;
    case "REPEAT":
      return "minule to bylo těžké, zopakuj to stejně.";
    case "TOO_HARD":
      return `minule to bylo moc těžké, uber ${suggestion.stepKg ? `${step} kg` : "opakování"}.`;
  }
}

/** What changes in the suggestion, in a word or two. */
function changeLabel(suggestion: LoadSuggestion): string {
  const step = suggestion.stepKg ? `${kg(suggestion.stepKg)} kg` : null;
  switch (suggestion.change) {
    case "INCREASE":
    case "EASY":
      return step ? `+${step}` : "víc opakování";
    case "DECREASE":
    case "TOO_HARD":
      return step ? `−${step}` : "méně opakování";
    case "MORE_REPS":
      return "víc opakování";
    case "ALL_SETS":
      return "všechny série";
    case "RETRY":
      return "zkusit znovu";
    case "REPEAT":
      return "stejně";
  }
}

export function bestLabel(best: PersonalBest): string {
  switch (best.type) {
    case "WEIGHT":
      return `Rekord ${kg(best.value)} kg`;
    case "ONE_REP_MAX":
      return `Odhad 1RM ${kg(best.value)} kg`;
    case "REPS":
      return `Rekord ${best.value} opak.`;
  }
}

function bestTitle(best: PersonalBest): string {
  switch (best.type) {
    case "WEIGHT":
      return `Nejtěžší váha dosud: ${kg(best.previous)} kg`;
    case "ONE_REP_MAX":
      return `Dosavadní odhad 1RM: ${kg(best.previous)} kg (váha × (1 + opakování / 30))`;
    case "REPS":
      return `Nejvíc opakování dosud: ${best.previous}`;
  }
}

/**
 * The sets logged for an exercise, the personal bests they set and, with next, what to try the next time. Nothing when
 * no sets were logged.
 */
export function LoggedSetsInfo({ sets, bests, next }: { sets: LoggedSet[]; bests: PersonalBest[]; next?: LoadSuggestion | null }) {
  if (sets.length === 0) return null;
  return (
    <span className="logged-sets-info">
      <small className="logged-sets">{formatSets(sets)}</small>
      {bests.map((best) => (
        <span className="best-chip" key={best.type} title={bestTitle(best)}><Icon name="sparkles" size={11} />{bestLabel(best)}</span>
      ))}
      {next && <small className="next-target"><b>Příště:</b> {formatSets(next.sets)} ({changeLabel(next)})</small>}
    </span>
  );
}
