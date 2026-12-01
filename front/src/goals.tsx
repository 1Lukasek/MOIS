import type { ExperienceLevel, Goal, PlanSettings, ProfileGoals } from "./api";
import { Icon } from "./ui";

export const goalLabels: Record<Goal, string> = {
  MUSCLE_GAIN: "Nabírání svalů",
  WEIGHT_LOSS: "Redukce hmotnosti",
  MAINTENANCE: "Udržení hmotnosti",
  FITNESS: "Zlepšení kondice",
};

export const levelLabels: Record<ExperienceLevel, string> = {
  BEGINNER: "Začátečník",
  INTERMEDIATE: "Středně pokročilý",
  ADVANCED: "Pokročilý",
};

const goalOptions: [Goal, string][] = [
  ["MUSCLE_GAIN", "Budování svalové hmoty a síly"],
  ["WEIGHT_LOSS", "Snížení tuku a udržení svalů"],
  ["MAINTENANCE", "Stabilní váha a zdravý pohyb"],
  ["FITNESS", "Výdrž, energie a zdraví"],
];

/** id = wger equipment id (see CzechNames in the backend). The gym chip is the gymAccess flag, so it has no id. */
const equipmentChips: { label: string; id: number | null }[] = [
  { label: "Plně vybavená posilovna", id: null },
  { label: "Jednoručky", id: 3 },
  { label: "Velká činka", id: 1 },
  { label: "Kladky", id: 12 },
  { label: "Vlastní váha", id: 7 },
];

const dayOptions = [1, 2, 3, 4, 5, 6, 7];
const durationOptions = [30, 45, 60, 75, 90, 120];

/** Form state of the training goals; numbers are kept as strings while typing. */
export type GoalsDraft = {
  goal: Goal;
  level: ExperienceLevel;
  days: string;
  weight: string;
  duration: string;
  gym: boolean;
  equipment: number[];
};

export const defaultGoals: GoalsDraft = {
  goal: "MUSCLE_GAIN", level: "INTERMEDIATE", days: "4", weight: "", duration: "60",
  gym: true, equipment: [3, 1, 12],
};

/** A profile without saved goals gives the defaults, the very same object. */
export function toDraft(goals: ProfileGoals): GoalsDraft {
  if (!goals.goal || !goals.level || !goals.workoutsPerWeek || !goals.workoutMinutes) return defaultGoals;
  return {
    goal: goals.goal, level: goals.level, days: String(goals.workoutsPerWeek),
    weight: goals.targetWeightKg == null ? "" : String(goals.targetWeightKg),
    duration: String(goals.workoutMinutes), gym: goals.gymAccess, equipment: goals.equipmentIds,
  };
}

export function toGoals(draft: GoalsDraft): ProfileGoals {
  const weight = draft.weight.trim().replace(",", ".");
  return {
    goal: draft.goal, level: draft.level, workoutsPerWeek: Number(draft.days),
    workoutMinutes: Number(draft.duration), targetWeightKg: weight ? Number(weight) : null,
    equipmentIds: draft.equipment, gymAccess: draft.gym,
  };
}

export function toSettings(draft: GoalsDraft): PlanSettings {
  return {
    goal: draft.goal, level: draft.level, workoutsPerWeek: Number(draft.days),
    workoutMinutes: Number(draft.duration), equipmentIds: draft.equipment, gymAccess: draft.gym,
  };
}

/** Goal, level, days, duration and equipment of the settings page and of the new plan dialog. */
export function GoalsFields({
  draft,
  onChange,
  showWeight = true,
}: {
  draft: GoalsDraft;
  onChange: (patch: Partial<GoalsDraft>) => void;
  showWeight?: boolean;
}) {
  const durations = durationOptions.includes(Number(draft.duration))
    ? durationOptions
    : [...durationOptions, Number(draft.duration)].sort((a, b) => a - b);
  const toggleEquipment = (id: number) => onChange({
    equipment: draft.equipment.includes(id) ? draft.equipment.filter((value) => value !== id) : [...draft.equipment, id],
  });

  return (
    <div className="[&_label]:text-sm [&_legend]:text-sm! [&_strong]:text-sm! [&_small]:text-sm! [&_select]:min-h-11 [&_select]:text-sm! [&_input]:min-h-11 [&_input]:text-sm!">
      <fieldset className="choice-section">
        <legend>Hlavní cíl</legend>
        <div className="choice-grid">
          {goalOptions.map(([goal, description]) => (
            <label className={`choice-card relative focus-within:ring-2 focus-within:ring-violet-500 ${draft.goal === goal ? "selected" : ""}`} key={goal}>
              <input checked={draft.goal === goal} onChange={() => onChange({ goal })} name="goal" type="radio" value={goal} />
              <span className="choice-check">{draft.goal === goal && <Icon name="check" size={13} />}</span>
              <span><strong>{goalLabels[goal]}</strong><small>{description}</small></span>
            </label>
          ))}
        </div>
      </fieldset>
      <div className="form-grid settings-form-gap">
        <label><span className="text-sm!">Tréninková úroveň</span><select value={draft.level} onChange={(event) => onChange({ level: event.target.value as ExperienceLevel })}>{(Object.keys(levelLabels) as ExperienceLevel[]).map((level) => <option value={level} key={level}>{levelLabels[level]}</option>)}</select></label>
        <label><span className="text-sm!">Počet tréninků týdně</span><select value={draft.days} onChange={(event) => onChange({ days: event.target.value })}>{dayOptions.map((days) => <option key={days}>{days}</option>)}</select></label>
        {showWeight && <label><span className="text-sm!">Cílová hmotnost (kg)</span><input type="number" min="30" max="300" step="0.1" value={draft.weight} onChange={(event) => onChange({ weight: event.target.value })} /></label>}
        <label><span className="text-sm!">Délka tréninku</span><select value={draft.duration} onChange={(event) => onChange({ duration: event.target.value })}>{durations.map((duration) => <option value={duration} key={duration}>{duration} minut</option>)}</select></label>
      </div>
      <fieldset className="choice-section equipment">
        <legend>Dostupné vybavení</legend>
        <div className="chip-options">
          {equipmentChips.map(({ label, id }) => (
            <label key={label} className="relative rounded-full focus-within:ring-2 focus-within:ring-violet-500">
              <input type="checkbox" checked={id === null ? draft.gym : draft.equipment.includes(id)} onChange={() => (id === null ? onChange({ gym: !draft.gym }) : toggleEquipment(id))} />
              <span className="min-h-11! text-sm!"><Icon name="check" size={14} />{label}</span>
            </label>
          ))}
        </div>
      </fieldset>
    </div>
  );
}
