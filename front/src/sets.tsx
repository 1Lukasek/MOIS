import type { LoggedSet, PersonalBest } from "./api";
import { Icon } from "./ui";

/** 62,5 for 62.5, without trailing zeros. */
export function kg(value: number): string {
  return value.toLocaleString("cs-CZ", { maximumFractionDigits: 2 });
}

/** "8 × 60 kg · 8 × 62,5 kg"; a set without weight is just "12 ×". */
export function formatSets(sets: { reps: number; weightKg: number | null }[]): string {
  return sets.map((set) => (set.weightKg ? `${set.reps} × ${kg(set.weightKg)} kg` : `${set.reps} ×`)).join(" · ");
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

/** The sets logged for an exercise and the personal bests they set. Nothing when no sets were logged. */
export function LoggedSetsInfo({ sets, bests }: { sets: LoggedSet[]; bests: PersonalBest[] }) {
  if (sets.length === 0) return null;
  return (
    <span className="logged-sets-info">
      <small className="logged-sets">{formatSets(sets)}</small>
      {bests.map((best) => (
        <span className="best-chip" key={best.type} title={bestTitle(best)}><Icon name="sparkles" size={11} />{bestLabel(best)}</span>
      ))}
    </span>
  );
}
