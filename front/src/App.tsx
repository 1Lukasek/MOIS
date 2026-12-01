import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import AuthScreen from "./AuthScreen";
import {
  ApiError,
  createMeal as createMealRequest,
  deleteMeal as deleteMealRequest,
  generateTrainingPlan,
  getExercise,
  getExerciseFilters,
  getFood,
  getGoals,
  getMeals,
  getTrainingPlan,
  saveGoals,
  searchExercises,
  searchFoods,
  type AuthSession,
  type ExerciseDetail,
  type ExerciseFilters,
  type ExerciseSummary,
  type ExperienceLevel,
  type Food,
  type FoodSearchResult,
  type Goal,
  type MealEntry,
  type MealType,
  type PageResponse,
  type PlanExercise,
  type ProfileGoals,
  type TrainingPlan,
} from "./api";

type IconName =
  | "activity"
  | "arrow"
  | "bot"
  | "calendar"
  | "chart"
  | "check"
  | "chevron"
  | "clock"
  | "dumbbell"
  | "food"
  | "home"
  | "plus"
  | "search"
  | "settings"
  | "sparkles"
  | "user";

function Icon({ name, size = 20 }: { name: IconName; size?: number }) {
  const paths: Record<IconName, React.ReactNode> = {
    activity: <path d="M3 12h4l2-7 4 14 2-7h6" />,
    arrow: <path d="m9 18 6-6-6-6" />,
    bot: (
      <>
        <rect x="4" y="6" width="16" height="13" rx="4" />
        <path d="M12 2v4M8.5 11h.01M15.5 11h.01M9 15h6" />
      </>
    ),
    calendar: (
      <>
        <rect x="3" y="5" width="18" height="16" rx="3" />
        <path d="M16 3v4M8 3v4M3 10h18" />
      </>
    ),
    chart: (
      <>
        <path d="M4 19V9M10 19V5M16 19v-7M22 19H2" />
      </>
    ),
    check: <path d="m5 12 4 4L19 6" />,
    chevron: <path d="m6 9 6 6 6-6" />,
    clock: (
      <>
        <circle cx="12" cy="12" r="9" />
        <path d="M12 7v5l3 2" />
      </>
    ),
    dumbbell: (
      <>
        <path d="M6.5 6.5v11M3.5 8.5v7M17.5 6.5v11M20.5 8.5v7M6.5 12h11" />
      </>
    ),
    food: (
      <>
        <path d="M7 3v7M4 3v4a3 3 0 0 0 6 0V3M7 10v11M16 3v18M16 3c3 1 4 4 4 7h-4" />
      </>
    ),
    home: (
      <>
        <path d="m3 11 9-8 9 8" />
        <path d="M5 10v10h14V10M9 20v-6h6v6" />
      </>
    ),
    plus: <path d="M12 5v14M5 12h14" />,
    search: (
      <>
        <circle cx="11" cy="11" r="7" />
        <path d="m20 20-4-4" />
      </>
    ),
    settings: (
      <>
        <circle cx="12" cy="12" r="3" />
        <path d="M19.4 15a1.7 1.7 0 0 0 .34 1.88l.06.06-2.83 2.83-.06-.06A1.7 1.7 0 0 0 15 19.4a1.7 1.7 0 0 0-1 .6 1.7 1.7 0 0 0-.4 1.1V21h-4v-.1A1.7 1.7 0 0 0 8.6 19.4a1.7 1.7 0 0 0-1.88.34l-.06.06-2.83-2.83.06-.06A1.7 1.7 0 0 0 4.6 15a1.7 1.7 0 0 0-.6-1 1.7 1.7 0 0 0-1.1-.4H3v-4h.1A1.7 1.7 0 0 0 4.6 8.6a1.7 1.7 0 0 0-.34-1.88l-.06-.06 2.83-2.83.06.06A1.7 1.7 0 0 0 9 4.6a1.7 1.7 0 0 0 1-.6 1.7 1.7 0 0 0 .4-1.1V3h4v.1A1.7 1.7 0 0 0 15.4 4a1.7 1.7 0 0 0 1.88-.34l.06-.06 2.83 2.83-.06.06A1.7 1.7 0 0 0 19.4 9c.15.38.37.72.66 1 .3.27.69.42 1.1.4H21v4h-.1a1.7 1.7 0 0 0-1.5.6Z" />
      </>
    ),
    sparkles: (
      <>
        <path d="m12 3 1.2 3.8L17 8l-3.8 1.2L12 13l-1.2-3.8L7 8l3.8-1.2L12 3ZM5 14l.8 2.2L8 17l-2.2.8L5 20l-.8-2.2L2 17l2.2-.8L5 14ZM19 13l.6 1.4L21 15l-1.4.6L19 17l-.6-1.4L17 15l1.4-.6L19 13Z" />
      </>
    ),
    user: (
      <>
        <circle cx="12" cy="8" r="4" />
        <path d="M4 21a8 8 0 0 1 16 0" />
      </>
    ),
  };

  return (
    <svg
      aria-hidden="true"
      fill="none"
      height={size}
      viewBox="0 0 24 24"
      width={size}
      stroke="currentColor"
      strokeLinecap="round"
      strokeLinejoin="round"
      strokeWidth="1.8"
    >
      {paths[name]}
    </svg>
  );
}

function Button({
  children,
  className = "",
  onClick,
  type = "button",
  disabled = false,
}: {
  children: React.ReactNode;
  className?: string;
  onClick?: () => void;
  type?: "button" | "submit";
  disabled?: boolean;
}) {
  return (
    <button className={className} disabled={disabled} onClick={onClick} type={type}>
      {children}
    </button>
  );
}

function NameTags({ items, empty }: { items: { id: number; name: string }[]; empty?: string }) {
  if (!items.length) return empty ? <p>{empty}</p> : null;
  return (
    <ul className="library-tags">
      {items.map((item) => <li className="library-tag" key={item.id}>{item.name}</li>)}
    </ul>
  );
}

function localDateString(date: Date): string {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

function currentWeek() {
  const today = new Date();
  const monday = new Date(today);
  monday.setDate(today.getDate() - ((today.getDay() + 6) % 7));
  return Array.from({ length: 7 }, (_, index) => {
    const date = new Date(monday);
    date.setDate(monday.getDate() + index);
    return {
      day: new Intl.DateTimeFormat("cs-CZ", { weekday: "short" })
        .format(date)
        .replace(/\.$/, "")
        .toLocaleUpperCase("cs-CZ"),
      date: date.getDate(),
      isoDate: localDateString(date),
    };
  });
}

const week = currentWeek();
const today = localDateString(new Date());
const mealTypeLabels: Record<MealType, string> = {
  BREAKFAST: "Snídaně",
  SNACK: "Svačina",
  LUNCH: "Oběd",
  DINNER: "Večeře",
};

const exercises = [
  { name: "Bench press", sets: "4 série", reps: "8 opakování", weight: "80 kg" },
  { name: "Incline DB press", sets: "3 série", reps: "10 opakování", weight: "24 kg" },
  { name: "Cable fly", sets: "3 série", reps: "12 opakování", weight: "18 kg" },
  { name: "Triceps pushdown", sets: "3 série", reps: "12 opakování", weight: "25 kg" },
];

type WorkoutExercise = {
  exerciseId: number;
  name: string;
  muscles: string[];
  prescription: string;
  rest: string;
};

type Workout = {
  day: string;
  title: string;
  meta: string;
  state: string;
  tone: string;
  focus: string;
  exercises: WorkoutExercise[];
};

const goalLabels: Record<Goal, string> = {
  MUSCLE_GAIN: "Nabírání svalů",
  WEIGHT_LOSS: "Redukce hmotnosti",
  MAINTENANCE: "Udržení hmotnosti",
  FITNESS: "Zlepšení kondice",
};

const levelLabels: Record<ExperienceLevel, string> = {
  BEGINNER: "Začátečník",
  INTERMEDIATE: "Středně pokročilý",
  ADVANCED: "Pokročilý",
};

/** Czech plural: 1 cvik, 2-4 cviky, 5 and more cviků. */
function plural(count: number, one: string, few: string, many: string): string {
  if (count === 1) return one;
  return count >= 2 && count <= 4 ? few : many;
}

function formatPrescription(exercise: PlanExercise): string {
  if (exercise.role === "CARDIO") return `${Math.round((exercise.durationSeconds ?? 0) / 60)} min`;
  const sets = `${exercise.sets} ${plural(exercise.sets, "série", "série", "sérií")}`;
  if (exercise.role === "TIMED") return `${sets} · ${exercise.durationSeconds} s`;
  const reps = exercise.repsMin === exercise.repsMax ? exercise.repsMin : `${exercise.repsMin}–${exercise.repsMax}`;
  return `${sets} · ${reps} opakování`;
}

function toWorkouts(plan: TrainingPlan): Workout[] {
  return plan.days.map((day) => {
    const date = week[day.weekday - 1];
    const isToday = date.isoDate === today;
    const muscles = [...new Set(day.exercises.flatMap((exercise) => exercise.muscles))].slice(0, 4);
    return {
      day: date.day,
      title: day.title,
      meta: `${day.exercises.length} ${plural(day.exercises.length, "cvik", "cviky", "cviků")} · ${day.estimatedMinutes} min`,
      state: isToday ? "Dnes" : "Naplánováno",
      tone: isToday ? "today" : "",
      focus: muscles.length ? muscles.join(" · ") : "Vytrvalost a kondice",
      exercises: day.exercises.map((exercise) => ({
        exerciseId: exercise.exerciseId,
        name: exercise.name,
        muscles: exercise.muscles,
        prescription: formatPrescription(exercise),
        rest: exercise.role === "CARDIO" ? "" : `${exercise.restSeconds} s`,
      })),
    };
  });
}

const libraryPageSize = 20;
const howToFailed = "Popis cviku se nepodařilo načíst.";

type Page = "dashboard" | "workouts" | "meals" | "stats" | "ai" | "settings";

const pageCopy: Record<Page, { eyebrow: string; title: string; subtitle: string }> = {
  dashboard: {
    eyebrow: "STŘEDA, 16. ŘÍJNA",
    title: "Dobré ráno, Jane",
    subtitle: "Dnes tě čeká silový trénink. Jdeš skvěle.",
  },
  workouts: {
    eyebrow: "TRÉNINKOVÝ PLÁN",
    title: "Tvoje tréninky",
    subtitle: "Týdenní plán podle tvého nastavení.",
  },
  meals: {
    eyebrow: "JÍDELNÍČEK",
    title: "Výživa na míru",
    subtitle: "Denní cíl 2 600 kcal pro zdravé nabírání svalů.",
  },
  stats: {
    eyebrow: "TVŮJ PROGRES",
    title: "Statistiky",
    subtitle: "Sleduj konzistenci, výkony a změny svého těla.",
  },
  ai: {
    eyebrow: "INTELIGENTNÍ ASISTENT",
    title: "FitPlanner AI",
    subtitle: "Upravuj svůj plán přirozeným jazykem.",
  },
  settings: {
    eyebrow: "TVŮJ ÚČET",
    title: "Nastavení",
    subtitle: "Spravuj svůj profil, cíle a preference aplikace.",
  },
};

const statisticsMonths = [
  [18, 16, 101200, 2590, 85.4, 65],
  [16, 13, 84200, 2520, 85.1, 67.5],
  [18, 15, 98600, 2560, 84.9, 70],
  [16, 14, 94300, 2610, 84.6, 72.5],
  [18, 16, 110400, 2580, 84.4, 75],
  [16, 14, 99500, 2540, 84.1, 77.5],
  [18, 15, 108200, 2600, 83.9, 80],
  [16, 13, 90100, 2530, 83.7, 80],
  [18, 16, 112600, 2570, 83.5, 82.5],
  [16, 14, 100500, 2550, 83.3, 82.5],
  [16, 12, 88950, 2510, 83, 85],
  [16, 14, 96420, 2548, 82.4, 92.5],
].map(([planned, completed, volume, calories, weight, bench], index) => ({
  planned, completed, volume, calories, weight, bench,
  end: new Date(2023, 10 + index, 16),
}));

function Statistics() {
  const [period, setPeriod] = useState<1 | 3 | 12>(1);
  const rows = statisticsMonths.slice(-period);
  const latest = rows[rows.length - 1];
  const previous = statisticsMonths[statisticsMonths.length - period - 1];
  const startingWeight = previous?.weight ?? 85.8;
  const startingBench = previous?.bench ?? 62.5;
  const total = rows.reduce((sum, row) => ({
    planned: sum.planned + row.planned,
    completed: sum.completed + row.completed,
    volume: sum.volume + row.volume,
    calories: sum.calories + row.calories,
  }), { planned: 0, completed: 0, volume: 0, calories: 0 });
  const consistency = Math.round(total.completed / total.planned * 100);
  const format = (value: number) => value.toLocaleString("cs-CZ", { maximumFractionDigits: 1 });
  const signed = (value: number) => `${value < 0 ? "−" : "+"}${format(Math.abs(value))}`;
  const shortDate = (date: Date) => `${date.getDate()}. ${date.getMonth() + 1}.`;
  const start = new Date(latest.end.getFullYear(), latest.end.getMonth() - period, 16);
  const weightChange = latest.weight - startingWeight;
  const benchChange = latest.bench - startingBench;
  const points = period === 1
    ? [0, .25, .5, .75, 1].map((fraction) => ({
        weight: startingWeight + weightChange * fraction,
        bench: startingBench + benchChange * fraction,
        end: new Date(start.getTime() + (latest.end.getTime() - start.getTime()) * fraction),
      }))
    : [{ weight: startingWeight, bench: startingBench, end: start }, ...rows];
  const minWeight = Math.floor(Math.min(...points.map((point) => point.weight)));
  const maxWeight = Math.ceil(Math.max(...points.map((point) => point.weight)));
  const path = points.map((point, index) =>
    `${index === 0 ? "M" : "L"}${index / (points.length - 1) * 600} ${15 + (maxWeight - point.weight) / Math.max(1, maxWeight - minWeight) * 160}`,
  ).join(" ");
  const maxBench = Math.max(...points.map((point) => point.bench));
  const summary = [
    ["Hmotnost", `${format(latest.weight)} kg`, `${signed(weightChange)} kg za období`, "green"],
    ["Tréninky", format(total.completed), `z ${total.planned} naplánovaných`, "purple"],
    ["Celkový objem", `${format(total.volume)} kg`, `Ø ${format(Math.round(total.volume / total.completed))} kg / trénink`, "orange"],
    ["Průměrný příjem", `${format(Math.round(total.calories / rows.length))} kcal`, `${Math.round(total.calories / rows.length / 2600 * 100)} % cíle`, "blue"],
  ];

  return (
    <section className="page-content">
      <div className="page-toolbar">
        <div className="segmented" role="group" aria-label="Období statistik">
          {([{ value: 1, label: "Poslední měsíc" }, { value: 3, label: "3 měsíce" }, { value: 12, label: "1 rok" }] as const).map((option) => (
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
          <Icon name="calendar" size={16} />{shortDate(start)} – {shortDate(latest.end)} {latest.end.getFullYear()}
        </span>
      </div>
      <p className="mb-4 text-sm text-slate-600">Ukázková data · {period === 1 ? "poslední měsíc" : period === 3 ? "poslední 3 měsíce" : "poslední rok"}</p>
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
          <div className="panel-heading">
            <div><span className="section-label">VÝVOJ HMOTNOSTI</span><h2>{format(latest.weight)} kg</h2></div>
            <span className="delta text-xs! text-green-800!">{signed(weightChange)} kg</span>
          </div>
          <div className="line-chart">
            <span className="chart-y top text-xs! text-slate-600!">{maxWeight}</span>
            <span className="chart-y middle text-xs! text-slate-600!">{format((minWeight + maxWeight) / 2)}</span>
            <span className="chart-y bottom text-xs! text-slate-600!">{minWeight}</span>
            <svg viewBox="0 0 600 190" preserveAspectRatio="none" role="img" aria-label={`Hmotnost za vybrané období: z ${format(startingWeight)} na ${format(latest.weight)} kg.`}>
              <defs><linearGradient id="stats-area" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stopColor="#8c5cf6" stopOpacity=".22" /><stop offset="1" stopColor="#8c5cf6" stopOpacity="0" /></linearGradient></defs>
              <path d={`${path} L600 190 L0 190Z`} fill="url(#stats-area)" />
              <path className="chart-line" d={path} />
            </svg>
            <div className="chart-labels text-xs! text-slate-600!">
              {[0, Math.floor((points.length - 1) / 2), points.length - 1].map((index) => <span key={index}>{shortDate(points[index].end)}</span>)}
            </div>
          </div>
        </article>
        <article className="panel consistency-card min-w-0">
          <span className="section-label">KONZISTENCE</span><h2>Tréninky za období</h2>
          <div className="donut" role="img" aria-label={`${consistency} % splněno, ${total.completed} dokončeno z ${total.planned} tréninků.`} style={{ background: `conic-gradient(#8c5cf6 0 ${consistency}%, #ece8ef ${consistency}% 100%)` }}>
            <span><strong>{consistency} %</strong><small className="text-sm! text-slate-600!">splněno</small></span>
          </div>
          <div className="legend flex-wrap text-xs! text-slate-600!"><span><i className="purple" />{total.completed} dokončeno</span><span><i />{total.planned - total.completed} vynecháno</span></div>
        </article>
      </div>
      <div className="bottom-stats">
        <article className="panel strength-card min-w-0">
          <div className="panel-heading"><div><span className="section-label">SÍLOVÝ PROGRES</span><h2>Bench press</h2></div><strong>{signed(benchChange)} kg</strong></div>
          <div className="bar-chart gap-1!" role="img" aria-label={`Bench press: z ${format(startingBench)} na ${format(latest.bench)} kg.`}>
            {points.map((point, index) => (
              <div key={index} title={`${shortDate(point.end)} ${format(point.bench)} kg`}>
                <i style={{ height: `${point.bench / maxBench * 78}%`, background: index === points.length - 1 ? "#8c5cf6" : "#d9ccf6" }} />
                <span className="text-xs text-slate-600">{points.length > 5 ? (index % 3 === 0 || index === points.length - 1 ? point.end.getMonth() + 1 : "") : shortDate(point.end)}</span>
              </div>
            ))}
          </div>
          <p className="mt-3 text-sm text-slate-600">Maximum na konci období: {format(latest.bench)} kg</p>
        </article>
        <article className="panel records-card">
          <span className="section-label">OSOBNÍ REKORDY ZA OBDOBÍ</span><h2>Nové maximum</h2>
          {[["Dřep s činkou", "11. října 2024", "120 kg"], ["Bench press", "4. října 2024", `${format(latest.bench)} kg`]].map(([name, date, value]) => (
            <div className="record" key={name}><span className="metric-icon purple"><Icon name="dumbbell" /></span><div><strong className="text-sm!">{name}</strong><small className="text-xs! text-slate-600!">{date}</small></div><strong>{value}</strong></div>
          ))}
        </article>
      </div>
    </section>
  );
}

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

type GoalsDraft = {
  goal: Goal; level: ExperienceLevel; days: string; weight: string; duration: string;
  gym: boolean; equipment: number[];
};

const defaultGoals: GoalsDraft = {
  goal: "MUSCLE_GAIN", level: "INTERMEDIATE", days: "4", weight: "", duration: "60",
  gym: true, equipment: [3, 1, 12],
};

function toDraft(goals: ProfileGoals): GoalsDraft {
  if (!goals.goal || !goals.level || !goals.workoutsPerWeek || !goals.workoutMinutes) return defaultGoals;
  return {
    goal: goals.goal, level: goals.level, days: String(goals.workoutsPerWeek),
    weight: goals.targetWeightKg == null ? "" : String(goals.targetWeightKg),
    duration: String(goals.workoutMinutes), gym: goals.gymAccess, equipment: goals.equipmentIds,
  };
}

function toGoals(draft: GoalsDraft): ProfileGoals {
  const weight = draft.weight.trim().replace(",", ".");
  return {
    goal: draft.goal, level: draft.level, workoutsPerWeek: Number(draft.days),
    workoutMinutes: Number(draft.duration), targetWeightKg: weight ? Number(weight) : null,
    equipmentIds: draft.equipment, gymAccess: draft.gym,
  };
}

function GoalsSettings({ token, onUnauthorized }: { token: string; onUnauthorized: () => void }) {
  const [draft, setDraft] = useState<GoalsDraft | null>(null);
  const [message, setMessage] = useState("");
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let cancelled = false;
    getGoals(token)
      .then((goals) => {
        if (cancelled) return;
        const loaded = toDraft(goals);
        setDraft(loaded);
        if (loaded === defaultGoals) setMessage("Cíle zatím nejsou uloženy. Zkontroluj hodnoty a ulož je.");
      })
      .catch((cause: unknown) => {
        if (cancelled) return;
        if (cause instanceof ApiError && cause.status === 401) {
          onUnauthorized();
          return;
        }
        setMessage(cause instanceof Error ? cause.message : "Cíle se nepodařilo načíst.");
      });
    return () => {
      cancelled = true;
    };
  }, [token]);

  if (!draft) {
    return <section className="panel settings-panel"><p role="status" className="text-sm">{message || "Načítám cíle…"}</p></section>;
  }

  const update = (patch: Partial<GoalsDraft>) => {
    setDraft({ ...draft, ...patch });
    setMessage("");
  };
  const toggleEquipment = (id: number) => update({
    equipment: draft.equipment.includes(id) ? draft.equipment.filter((value) => value !== id) : [...draft.equipment, id],
  });
  const durations = durationOptions.includes(Number(draft.duration))
    ? durationOptions
    : [...durationOptions, Number(draft.duration)].sort((a, b) => a - b);

  function save() {
    if (!draft) return;
    setSaving(true);
    setMessage("");
    saveGoals(token, toGoals(draft))
      .then((saved) => {
        setDraft(toDraft(saved));
        setMessage("Cíle byly uloženy. Nový plán vytvoříš na stránce Tréninky.");
      })
      .catch((cause: unknown) => {
        if (cause instanceof ApiError && cause.status === 401) {
          onUnauthorized();
          return;
        }
        setMessage(cause instanceof Error ? cause.message : "Cíle se nepodařilo uložit.");
      })
      .finally(() => setSaving(false));
  }

  return (
    <form className="panel settings-panel [&_label]:text-sm [&_legend]:text-sm! [&_strong]:text-sm! [&_small]:text-sm! [&_select]:min-h-11 [&_select]:text-sm! [&_input]:min-h-11 [&_input]:text-sm!"
      onSubmit={(event) => { event.preventDefault(); save(); }}>
      <div className="settings-heading"><h2>Cíle a tréninkový plán</h2><p className="text-sm!">Nastav si hlavní cíl, zkušenosti a časové možnosti.</p></div>
      <fieldset className="choice-section">
        <legend>Hlavní cíl</legend>
        <div className="choice-grid">
          {goalOptions.map(([goal, description]) => (
            <label className={`choice-card relative focus-within:ring-2 focus-within:ring-violet-500 ${draft.goal === goal ? "selected" : ""}`} key={goal}>
              <input checked={draft.goal === goal} onChange={() => update({ goal })} name="goal" type="radio" value={goal} />
              <span className="choice-check">{draft.goal === goal && <Icon name="check" size={13} />}</span>
              <span><strong>{goalLabels[goal]}</strong><small>{description}</small></span>
            </label>
          ))}
        </div>
      </fieldset>
      <div className="form-grid settings-form-gap">
        <label><span className="text-sm!">Tréninková úroveň</span><select value={draft.level} onChange={(event) => update({ level: event.target.value as ExperienceLevel })}>{(Object.keys(levelLabels) as ExperienceLevel[]).map((level) => <option value={level} key={level}>{levelLabels[level]}</option>)}</select></label>
        <label><span className="text-sm!">Počet tréninků týdně</span><select value={draft.days} onChange={(event) => update({ days: event.target.value })}>{dayOptions.map((days) => <option key={days}>{days}</option>)}</select></label>
        <label><span className="text-sm!">Cílová hmotnost (kg)</span><input type="number" min="30" max="300" step="0.1" value={draft.weight} onChange={(event) => update({ weight: event.target.value })} /></label>
        <label><span className="text-sm!">Délka tréninku</span><select value={draft.duration} onChange={(event) => update({ duration: event.target.value })}>{durations.map((duration) => <option value={duration} key={duration}>{duration} minut</option>)}</select></label>
      </div>
      <fieldset className="choice-section equipment">
        <legend>Dostupné vybavení</legend>
        <div className="chip-options">
          {equipmentChips.map(({ label, id }) => (
            <label key={label} className="relative rounded-full focus-within:ring-2 focus-within:ring-violet-500">
              <input type="checkbox" checked={id === null ? draft.gym : draft.equipment.includes(id)} onChange={() => (id === null ? update({ gym: !draft.gym }) : toggleEquipment(id))} />
              <span className="min-h-11! text-sm!"><Icon name="check" size={14} />{label}</span>
            </label>
          ))}
        </div>
      </fieldset>
      <p className="mt-5 text-sm text-slate-600">Nastavení se ukládá do tvého účtu. Existující plán se automaticky nepřepisuje, nový vytvoříš na stránce Tréninky.</p>
      <div className="mt-4"><Button className="accent-button" type="submit" disabled={saving}>{saving ? "Ukládám…" : "Uložit cíle"}</Button></div>
      <p role="status" className="mt-3 text-sm">{message}</p>
    </form>
  );
}

function AutoSettingsPanel({ section, children }: { section: string; children: React.ReactNode }) {
  const panel = useRef<HTMLElement>(null);
  const [message, setMessage] = useState("");
  const storageKey = `fitplanner-settings-${section}`;
  useLayoutEffect(() => {
    try {
      const stored: unknown = JSON.parse(localStorage.getItem(storageKey) ?? "null");
      if (!Array.isArray(stored)) return;
      panel.current?.querySelectorAll<HTMLInputElement | HTMLSelectElement>("input, select").forEach((field, index) => {
        const value = stored[index];
        if (field instanceof HTMLInputElement && field.type === "checkbox") {
          if (typeof value === "boolean") field.checked = value;
        } else if (typeof value === "string") field.value = value;
      });
    } catch {
      setMessage("Úložiště není dostupné. Změny mohou platit jen po dobu otevření této sekce.");
    }
  }, [storageKey]);
  return (
    <article ref={panel} className="panel settings-panel" onChange={() => {
      const values = Array.from(panel.current?.querySelectorAll<HTMLInputElement | HTMLSelectElement>("input, select") ?? [])
        .map((field) => field instanceof HTMLInputElement && field.type === "checkbox" ? field.checked : field.value);
      try {
        localStorage.setItem(storageKey, JSON.stringify(values));
        setMessage("Změna byla automaticky uložena v tomto prohlížeči.");
      } catch {
        setMessage("Změnu se nepodařilo uložit. Platí jen do opuštění této sekce.");
      }
    }}>
      {children}
      <p className="mt-5 text-sm text-slate-600" role="status">
        {message || "Změny se ukládají automaticky pouze v tomto prohlížeči."}
      </p>
    </article>
  );
}

const darkThemeClasses = [
  "bg-[#141218]! text-slate-100 [&_*]:border-[#433c4e]!",
  "[&_:is(.panel,.metric-card,.stat-card,.week-strip,.workout-day-card,.workout-modal,.assistant-drawer)]:bg-[#211d28]!",
  "[&_:is(.plan-overview,.workout-detail-hero)]:bg-none!",
  "[&_:is(input,select,.segmented,.outline-button,.outline-small,.search-button,.icon-button,.library-card,.conversation-body,.ai-compose,.assistant-input,.database-search,.library-search,.settings-actions,.quiet-hours)]:bg-[#2b2534]!",
  "[&_:is(.chat-bubble,.ai-message,.segmented_button.selected,.settings-nav_button.active)]:bg-[#342b42]!",
  "[&_:is(.choice-card.selected,.chip-options_input:checked+span,.meal-nutrition-grid>div,.ingredient-section_span,.detail-stats_span,.rest-pill,.library-tag,kbd)]:bg-[#342b42]!",
  "[&_:is(.donut,.calorie-ring)]:after:bg-[#211d28]!",
  "[&_:is(h1,h2,h3,strong,input,select,.exercise-weight,.day-button,.segmented_button,.settings-nav_button,.outline-small,.outline-button,.choice-section_legend,.form-grid_label>span)]:text-slate-100!",
  "[&_:is(p,small,.subtitle,.workout-meta,.macro-list_span,.meal-main>span,.goal-numbers,.macro-progress>span,.history-row,.history-head,.chart-y,.chart-labels,.legend,.bar-chart_span,.text-slate-600,.text-slate-700)]:text-slate-300!",
  "[&_:is(.ghost-button,.card-link,.back-button,.section-label,.eyebrow,.detail-exercise-main>span,.howto-toggle,.library-card_div>span,.library-tag)]:text-violet-300!",
  "[&_:is(.metric-icon,.meal-icon,.library-icon,.day-tile,.detail-exercise-number,.muscle-visual)]:bg-[#382c4b]!",
  "[&_:is(.metric-icon,.meal-icon,.library-icon,.day-tile,.detail-exercise-number,.muscle-visual)]:text-violet-200!",
  "[&_:is(.trend,.delta)]:bg-[#193e30]! [&_:is(.trend,.delta)]:text-emerald-200!",
  "[&_.line-chart]:bg-[repeating-linear-gradient(to_bottom,#433c4e_0_1px,transparent_1px_63px)]!",
].join(" ");

const authStorageKey = "fitplanner-session";

function readAuthSession(): AuthSession | null {
  try {
    const stored = localStorage.getItem(authStorageKey);
    if (!stored) return null;
    const session: unknown = JSON.parse(stored);
    if (
      typeof session !== "object" ||
      session === null ||
      !("token" in session) ||
      typeof session.token !== "string" ||
      !("expiresAt" in session) ||
      typeof session.expiresAt !== "string" ||
      new Date(session.expiresAt).getTime() <= Date.now()
    ) {
      localStorage.removeItem(authStorageKey);
      return null;
    }
    return { token: session.token, expiresAt: session.expiresAt };
  } catch {
    return null;
  }
}

function App() {
  const [authSession, setAuthSession] = useState<AuthSession | null>(readAuthSession);
  const [theme, setTheme] = useState<"light" | "dark">(() => {
    try { return localStorage.getItem("fitplanner-theme") === "dark" ? "dark" : "light"; }
    catch { return "light"; }
  });
  const [themeMessage, setThemeMessage] = useState("");
  useEffect(() => {
    document.documentElement.style.colorScheme = theme;
    document.body.style.backgroundColor = theme === "dark" ? "#141218" : "#f7f6f3";
  }, [theme]);
  function changeTheme(next: "light" | "dark") {
    setTheme(next);
    try {
      localStorage.setItem("fitplanner-theme", next);
      setThemeMessage("Vzhled byl uložen v tomto prohlížeči.");
    } catch {
      setThemeMessage("Vzhled je změněn pouze pro tuto relaci; úložiště není dostupné.");
    }
  }
  const [activePage, setActivePage] = useState<Page>("dashboard");
  const [settingsTab, setSettingsTab] = useState("profile");
  const [selectedDay, setSelectedDay] = useState(today);
  const [completed, setCompleted] = useState<number[]>([0]);
  const [assistantOpen, setAssistantOpen] = useState(false);
  const [aiText, setAiText] = useState("");
  const [aiReply, setAiReply] = useState("");
  const [workoutTab, setWorkoutTab] = useState<"plan" | "history" | "library">("plan");
  const [selectedWorkout, setSelectedWorkout] = useState<Workout | null>(null);
  const [plan, setPlan] = useState<TrainingPlan | null>(null);
  const [planLoaded, setPlanLoaded] = useState(false);
  const [planGenerating, setPlanGenerating] = useState(false);
  const [planError, setPlanError] = useState("");
  const [customWorkouts, setCustomWorkouts] = useState<Workout[]>([]);
  const [howTo, setHowTo] = useState<Record<number, string>>({});
  const [openHowTo, setOpenHowTo] = useState<number | null>(null);
  const planWorkouts = useMemo(() => (plan ? toWorkouts(plan) : []), [plan]);
  const workouts = useMemo(() => [...planWorkouts, ...customWorkouts], [planWorkouts, customWorkouts]);
  const [newWorkoutOpen, setNewWorkoutOpen] = useState(false);
  const [newWorkoutName, setNewWorkoutName] = useState("");
  const [newWorkoutDay, setNewWorkoutDay] = useState("SO");
  const [newWorkoutFocus, setNewWorkoutFocus] = useState("");
  const [libraryQuery, setLibraryQuery] = useState("");
  const [librarySearch, setLibrarySearch] = useState("");
  const [libraryCategory, setLibraryCategory] = useState<number | null>(null);
  const [libraryMuscle, setLibraryMuscle] = useState<number | null>(null);
  const [libraryEquipment, setLibraryEquipment] = useState<number | null>(null);
  const [libraryPage, setLibraryPage] = useState(0);
  const [libraryResult, setLibraryResult] = useState<PageResponse<ExerciseSummary> | null>(null);
  const [libraryLoading, setLibraryLoading] = useState(false);
  const [libraryError, setLibraryError] = useState("");
  const [exerciseFilters, setExerciseFilters] = useState<ExerciseFilters | null>(null);
  const [selectedExercise, setSelectedExercise] = useState<ExerciseDetail | null>(null);
  const [exerciseDetailLoading, setExerciseDetailLoading] = useState(false);
  const [mealEntries, setMealEntries] = useState<MealEntry[]>([]);
  const [mealLoading, setMealLoading] = useState(false);
  const [mealSubmitting, setMealSubmitting] = useState(false);
  const [mealError, setMealError] = useState("");
  const [selectedMeal, setSelectedMeal] = useState<MealEntry | null>(null);
  const [addMealOpen, setAddMealOpen] = useState(false);
  const [foodDatabaseOpen, setFoodDatabaseOpen] = useState(false);
  const [foodQuery, setFoodQuery] = useState("");
  const [submittedFoodQuery, setSubmittedFoodQuery] = useState("");
  const [foodSearchRevision, setFoodSearchRevision] = useState(0);
  const [foods, setFoods] = useState<FoodSearchResult[]>([]);
  const [foodLoading, setFoodLoading] = useState(false);
  const [foodError, setFoodError] = useState("");
  const [selectedFood, setSelectedFood] = useState<Food | null>(null);
  const [selectedFoodResult, setSelectedFoodResult] = useState<FoodSearchResult | null>(null);
  const [foodDetailLoading, setFoodDetailLoading] = useState(false);
  const [newMealType, setNewMealType] = useState<MealType>("SNACK");
  const [newMealTime, setNewMealTime] = useState("15:00");
  const [newMealAmount, setNewMealAmount] = useState("100");
  const dateLabel = useMemo(
    () => week.find((item) => item.isoDate === selectedDay)?.day ?? "",
    [selectedDay],
  );
  const dayMeals = mealEntries;
  const dayNutrition = useMemo(
    () =>
      dayMeals.reduce(
        (totals, meal) => ({
          kcal: totals.kcal + meal.kcal,
          protein: totals.protein + meal.proteinG,
          carbs: totals.carbs + meal.carbsG,
          fat: totals.fat + meal.fatG,
        }),
        { kcal: 0, protein: 0, carbs: 0, fat: 0 },
      ),
    [dayMeals],
  );
  const selectedDateLabel = new Intl.DateTimeFormat("cs-CZ", {
    day: "numeric",
    month: "long",
  })
    .format(new Date(`${selectedDay}T12:00:00`))
    .toLocaleUpperCase("cs-CZ");

  useEffect(() => {
    if (!authSession) {
      setMealEntries([]);
      return;
    }

    let cancelled = false;
    setMealLoading(true);
    setMealError("");
    setMealEntries([]);
    getMeals(authSession.token, selectedDay)
      .then((entries) => {
        if (!cancelled) setMealEntries(entries);
      })
      .catch((cause: unknown) => {
        if (cancelled) return;
        if (cause instanceof ApiError && cause.status === 401) {
          signOut();
          return;
        }
        setMealError(cause instanceof Error ? cause.message : "Jídelníček se nepodařilo načíst.");
      })
      .finally(() => {
        if (!cancelled) setMealLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, [authSession, selectedDay]);

  useEffect(() => {
    if (!foodDatabaseOpen || !authSession) return;

    let cancelled = false;
    setFoodLoading(true);
    setFoodError("");
    searchFoods(authSession.token, submittedFoodQuery)
      .then((result) => {
        if (!cancelled) setFoods(result);
      })
      .catch((cause: unknown) => {
        if (cancelled) return;
        if (cause instanceof ApiError && cause.status === 401) {
          signOut();
          return;
        }
        setFoodError(cause instanceof Error ? cause.message : "Potraviny se nepodařilo načíst.");
      })
      .finally(() => {
        if (!cancelled) setFoodLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, [authSession, foodDatabaseOpen, foodSearchRevision, submittedFoodQuery]);

  const libraryOpen = activePage === "workouts" && workoutTab === "library";

  // Typing pause before searching; the page resets together with the query in one render.
  useEffect(() => {
    const timer = window.setTimeout(() => {
      setLibrarySearch(libraryQuery.trim());
      setLibraryPage(0);
    }, 300);
    return () => window.clearTimeout(timer);
  }, [libraryQuery]);

  useEffect(() => {
    if (!libraryOpen || !authSession || exerciseFilters) return;

    let cancelled = false;
    getExerciseFilters(authSession.token)
      .then((filters) => {
        if (!cancelled) setExerciseFilters(filters);
      })
      .catch((cause: unknown) => {
        if (cancelled) return;
        if (cause instanceof ApiError && cause.status === 401) {
          signOut();
          return;
        }
        setLibraryError(cause instanceof Error ? cause.message : "Filtry se nepodařilo načíst.");
      });

    return () => {
      cancelled = true;
    };
  }, [authSession, libraryOpen, exerciseFilters]);

  useEffect(() => {
    if (!libraryOpen || !authSession) return;

    let cancelled = false;
    setLibraryLoading(true);
    setLibraryError("");
    searchExercises(authSession.token, {
      q: librarySearch,
      categoryId: libraryCategory,
      muscleId: libraryMuscle,
      equipmentId: libraryEquipment,
      page: libraryPage,
      size: libraryPageSize,
    })
      .then((result) => {
        if (!cancelled) setLibraryResult(result);
      })
      .catch((cause: unknown) => {
        if (cancelled) return;
        if (cause instanceof ApiError && cause.status === 401) {
          signOut();
          return;
        }
        setLibraryError(cause instanceof Error ? cause.message : "Cviky se nepodařilo načíst.");
      })
      .finally(() => {
        if (!cancelled) setLibraryLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, [authSession, libraryOpen, librarySearch, libraryCategory, libraryMuscle, libraryEquipment, libraryPage]);

  useEffect(() => {
    if (activePage !== "workouts" || !authSession || planLoaded) return;

    let cancelled = false;
    getTrainingPlan(authSession.token)
      .then((loaded) => {
        if (cancelled) return;
        setPlan(loaded);
        setPlanLoaded(true);
      })
      .catch((cause: unknown) => {
        if (cancelled) return;
        if (cause instanceof ApiError && cause.status === 401) {
          signOut();
          return;
        }
        setPlanError(cause instanceof Error ? cause.message : "Plán se nepodařilo načíst.");
      });

    return () => {
      cancelled = true;
    };
  }, [authSession, activePage, planLoaded]);

  function changeLibraryFilter(setFilter: (id: number | null) => void, value: string) {
    setFilter(value ? Number(value) : null);
    setLibraryPage(0);
  }

  function openExercise(summary: ExerciseSummary) {
    if (!authSession) return;
    setSelectedExercise({ ...summary, description: null });
    setExerciseDetailLoading(true);
    getExercise(authSession.token, summary.id)
      .then((detail) => setSelectedExercise((current) => (current?.id === detail.id ? detail : current)))
      .catch((cause: unknown) => {
        if (cause instanceof ApiError && cause.status === 401) {
          signOut();
          return;
        }
        setLibraryError(cause instanceof Error ? cause.message : "Cvik se nepodařilo načíst.");
      })
      .finally(() => setExerciseDetailLoading(false));
  }

  function signOut() {
    try {
      localStorage.removeItem(authStorageKey);
    } catch {
      setMealError("Relaci se nepodařilo odstranit z úložiště prohlížeče.");
    }
    setAuthSession(null);
    setSelectedMeal(null);
    setMealEntries([]);
    setPlan(null);
    setPlanLoaded(false);
    setPlanError("");
    setCustomWorkouts([]);
    setSelectedWorkout(null);
  }

  function acceptSession(session: AuthSession) {
    try {
      localStorage.setItem(authStorageKey, JSON.stringify(session));
    } catch {
      setMealError("Přihlášení platí pouze do zavření této stránky; relaci nelze uložit.");
    }
    setAuthSession(session);
  }

  function generatePlan() {
    if (!authSession) return;
    setPlanGenerating(true);
    setPlanError("");
    generateTrainingPlan(authSession.token)
      .then((generated) => {
        setPlan(generated);
        setPlanLoaded(true);
        setSelectedWorkout(null);
        setOpenHowTo(null);
      })
      .catch((cause: unknown) => {
        if (cause instanceof ApiError && cause.status === 401) {
          signOut();
          return;
        }
        setPlanError(cause instanceof Error ? cause.message : "Plán se nepodařilo vytvořit.");
      })
      .finally(() => setPlanGenerating(false));
  }

  function toggleHowTo(exerciseId: number) {
    if (openHowTo === exerciseId) {
      setOpenHowTo(null);
      return;
    }
    setOpenHowTo(exerciseId);
    if (!authSession || (howTo[exerciseId] !== undefined && howTo[exerciseId] !== howToFailed)) return;
    getExercise(authSession.token, exerciseId)
      .then((detail) => setHowTo((current) => ({ ...current, [exerciseId]: detail.description ?? "Popis cviku zatím není k dispozici." })))
      .catch((cause: unknown) => {
        if (cause instanceof ApiError && cause.status === 401) {
          signOut();
          return;
        }
        setHowTo((current) => ({ ...current, [exerciseId]: howToFailed }));
      });
  }

  function openHistoryWorkout(title: string) {
    const workout = workouts.find((item) => item.title === title);
    if (workout) setSelectedWorkout(workout);
  }

  function toggleExercise(index: number) {
    setCompleted((current) =>
      current.includes(index) ? current.filter((item) => item !== index) : [...current, index],
    );
  }

  function sendAiCommand() {
    if (!aiText.trim()) return;
    setAiReply(
      "Hotovo. Trénink jsem upravil podle tvého požadavku a zachoval celkový týdenní objem.",
    );
    setAiText("");
  }

  function createWorkout() {
    if (!newWorkoutName.trim()) return;
    const workout: Workout = {
      day: newWorkoutDay,
      title: newWorkoutName.trim(),
      meta: "0 cviků · nový trénink",
      state: "Naplánováno",
      tone: "",
      focus: newWorkoutFocus.trim() || "Vlastní tréninkový cíl",
      exercises: [],
    };
    setCustomWorkouts((current) => [...current, workout]);
    setNewWorkoutName("");
    setNewWorkoutFocus("");
    setNewWorkoutOpen(false);
    setWorkoutTab("plan");
    setSelectedWorkout(workout);
  }

  function openFoodSearch() {
    setFoodQuery("");
    setSubmittedFoodQuery("");
    setFoodSearchRevision((revision) => revision + 1);
    setFoods([]);
    setFoodError("");
    setFoodDatabaseOpen(true);
  }

  function openAddMeal(food: FoodSearchResult) {
    if (!authSession) return;
    setSelectedFoodResult(food);
    setSelectedFood(null);
    setNewMealAmount("100");
    setMealError("");
    setFoodDatabaseOpen(false);
    setAddMealOpen(true);
    setFoodDetailLoading(true);
    getFood(authSession.token, food.code)
      .then(setSelectedFood)
      .catch((cause: unknown) => {
        if (cause instanceof ApiError && cause.status === 401) {
          signOut();
        } else {
          setMealError(cause instanceof Error ? cause.message : "Nutriční údaje se nepodařilo načíst.");
        }
      })
      .finally(() => setFoodDetailLoading(false));
  }

  async function createMeal() {
    if (!authSession || !selectedFood) return;
    const amountGrams = Number(newMealAmount);
    if (!Number.isFinite(amountGrams) || amountGrams < 1 || amountGrams > 5000) {
      setMealError("Množství musí být od 1 do 5 000 g.");
      return;
    }

    setMealSubmitting(true);
    setMealError("");
    try {
      const entry = await createMealRequest(authSession.token, {
        date: selectedDay,
        mealType: newMealType,
        time: newMealTime,
        foodCode: selectedFood.code,
        amountGrams,
      });
      setMealEntries((current) =>
        [...current, entry].sort((a, b) => a.time.localeCompare(b.time)),
      );
      setSelectedMeal(entry);
      setSelectedFood(null);
      setAddMealOpen(false);
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) {
        signOut();
      } else {
        setMealError(cause instanceof Error ? cause.message : "Jídlo se nepodařilo uložit.");
      }
    } finally {
      setMealSubmitting(false);
    }
  }

  async function removeMeal(mealId: number) {
    if (!authSession) return;
    setMealError("");
    try {
      await deleteMealRequest(authSession.token, mealId);
      setMealEntries((current) => current.filter((entry) => entry.id !== mealId));
      setSelectedMeal(null);
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) {
        signOut();
      } else {
        setMealError(cause instanceof Error ? cause.message : "Jídlo se nepodařilo odebrat.");
      }
    }
  }

  if (!authSession) return <AuthScreen onAuthenticated={acceptSession} />;

  return (
    <div className={`app-shell overflow-x-hidden [&_button:focus-visible]:outline-2 [&_button:focus-visible]:outline-violet-500 [&_input:focus-visible]:outline-2 [&_input:focus-visible]:outline-violet-500 [&_select:focus-visible]:outline-2 [&_select:focus-visible]:outline-violet-500 ${theme === "dark" ? darkThemeClasses : ""}`}>
      <aside className="sidebar">
        <div className="brand">
          <span className="brand-mark"><Icon name="activity" size={22} /></span>
          <span>FitPlanner</span>
        </div>
        <nav className="nav-list" aria-label="Hlavní navigace">
          <Button className={`nav-item ${activePage === "dashboard" ? "active" : ""}`} onClick={() => setActivePage("dashboard")}><Icon name="home" />Přehled</Button>
          <Button className={`nav-item ${activePage === "workouts" ? "active" : ""}`} onClick={() => setActivePage("workouts")}><Icon name="dumbbell" />Tréninky</Button>
          <Button className={`nav-item ${activePage === "meals" ? "active" : ""}`} onClick={() => setActivePage("meals")}><Icon name="food" />Jídelníček</Button>
          <Button className={`nav-item ${activePage === "stats" ? "active" : ""}`} onClick={() => setActivePage("stats")}><Icon name="chart" />Statistiky</Button>
          <Button className={`nav-item ${activePage === "ai" ? "active" : ""}`} onClick={() => setActivePage("ai")}><Icon name="bot" />AI asistent<span className="nav-badge">AI</span></Button>
          <Button className={`nav-item mobile-settings ${activePage === "settings" ? "active" : ""}`} onClick={() => setActivePage("settings")}><Icon name="settings" />Nastavení</Button>
        </nav>
        <div className="sidebar-bottom">
          <Button className={`nav-item ${activePage === "settings" ? "active" : ""}`} onClick={() => setActivePage("settings")}><Icon name="settings" />Nastavení</Button>
          <div className="profile-mini">
            <span className="avatar">JN</span>
            <span><strong>FitPlanner účet</strong><small>Jídelníček se ukládá</small></span>
          </div>
          <Button className="nav-item" onClick={signOut}>Odhlásit se</Button>
        </div>
      </aside>

      <main className="main">
        <header className="topbar">
          <div>
            <p className="eyebrow">{pageCopy[activePage].eyebrow}</p>
            <h1>{pageCopy[activePage].title}</h1>
            <p className="subtitle">{activePage === "workouts" && plan ? `Plán na ${plan.daysPerWeek} ${plural(plan.daysPerWeek, "den", "dny", "dní")} týdně · ${goalLabels[plan.goal]}` : pageCopy[activePage].subtitle}</p>
          </div>
          <div className="top-actions">
            <Button className="search-button"><Icon name="search" size={18} /><span>Hledat</span><kbd>⌘ K</kbd></Button>
            <Button className="icon-button" onClick={() => setAssistantOpen(true)}><Icon name="sparkles" /></Button>
          </div>
        </header>

        {activePage === "dashboard" && <>
        <section className="week-strip" aria-label="Výběr dne">
          <Button className="week-arrow"><Icon name="arrow" size={17} /></Button>
          {week.map((item) => (
            <Button
              className={`day-button ${selectedDay === item.isoDate ? "selected" : ""}`}
              key={item.isoDate}
              onClick={() => { setSelectedDay(item.isoDate); setSelectedMeal(null); }}
            >
              <span>{item.day}</span>
              <strong>{item.date}</strong>
              {item.isoDate === today && <i />}
            </Button>
          ))}
          <Button className="week-arrow next"><Icon name="arrow" size={17} /></Button>
        </section>

        <section className="metrics-grid">
          <article className="metric-card">
            <span className="metric-icon purple"><Icon name="dumbbell" /></span>
            <div><p>Tréninky tento týden</p><strong>2 <small>/ 4</small></strong></div>
            <div className="mini-bars">{[0, 1, 2, 3].map((item) => <i key={item} />)}</div>
          </article>
          <article className="metric-card">
            <span className="metric-icon orange"><Icon name="activity" /></span>
            <div><p>Dnešní aktivita</p><strong>6 420 <small>kroků</small></strong></div>
            <span className="trend">+12 %</span>
          </article>
          <article className="metric-card">
            <span className="metric-icon green"><Icon name="chart" /></span>
            <div><p>Aktuální hmotnost</p><strong>82,4 <small>kg</small></strong></div>
            <span className="delta">−0,6 kg</span>
          </article>
        </section>

        <section className="content-grid">
          <article className="panel workout-panel">
            <div className="panel-heading">
              <div><span className="section-label">DNEŠNÍ TRÉNINK · {dateLabel}</span><h2>Hrudník & triceps</h2></div>
              <Button className="ghost-button">Detail plánu <Icon name="arrow" size={16} /></Button>
            </div>
            <div className="workout-meta">
              <span><Icon name="clock" size={17} /> 55 min</span>
              <span><Icon name="dumbbell" size={17} /> 13 sérií</span>
              <span><Icon name="activity" size={17} /> Střední intenzita</span>
            </div>
            <div className="exercise-list">
              {exercises.map((exercise, index) => {
                const done = completed.includes(index);
                return (
                  <div className={`exercise-row ${done ? "done" : ""}`} key={exercise.name}>
                    <Button className="check-button" onClick={() => toggleExercise(index)}>
                      {done && <Icon name="check" size={16} />}
                    </Button>
                    <span className="exercise-number">{String(index + 1).padStart(2, "0")}</span>
                    <div className="exercise-name"><strong>{exercise.name}</strong><small>{exercise.sets} · {exercise.reps}</small></div>
                    <strong className="exercise-weight">{exercise.weight}</strong>
                    <Button className="row-arrow"><Icon name="arrow" size={17} /></Button>
                  </div>
                );
              })}
            </div>
            <Button className="primary-button" onClick={() => setCompleted([0, 1, 2, 3])}>
              <Icon name="dumbbell" size={18} /> Zahájit trénink
            </Button>
          </article>

          <div className="right-column">
            <article className="panel nutrition-panel">
              <div className="panel-heading compact">
                <div><span className="section-label">VÝŽIVA</span><h2>Dnešní přehled</h2></div>
                <Button className="more-button">•••</Button>
              </div>
              <div className="calorie-summary">
                <div className="calorie-ring" style={{ background: `conic-gradient(#8c5cf6 0 ${Math.min(100, dayNutrition.kcal / 2600 * 100)}%, #ede8f5 ${Math.min(100, dayNutrition.kcal / 2600 * 100)}% 100%)` }}>
                  <span><strong>{Math.round(dayNutrition.kcal).toLocaleString("cs-CZ")}</strong><small>z 2 600 kcal</small></span>
                </div>
                <div className="macro-list">
                  <div><span><i className="protein" />Bílkoviny</span><strong>{Math.round(dayNutrition.protein)} <small>/ 160 g</small></strong></div>
                  <div><span><i className="carbs" />Sacharidy</span><strong>{Math.round(dayNutrition.carbs)} <small>/ 300 g</small></strong></div>
                  <div><span><i className="fats" />Tuky</span><strong>{Math.round(dayNutrition.fat)} <small>/ 75 g</small></strong></div>
                </div>
              </div>
              <div className="meal-list">
                {dayMeals.slice(0, 4).map((meal, index) => (
                  <div className="meal-row" key={meal.id}>
                    <span className={`meal-icon meal-${index}`}><Icon name="food" size={17} /></span>
                    <div><strong>{mealTypeLabels[meal.mealType]}</strong><small>{meal.foodName} · {meal.amountGrams} g</small></div>
                    <span><strong>{meal.kcal} kcal</strong><small>{meal.time}</small></span>
                  </div>
                ))}
                {!dayMeals.length && <p className="no-food-results">Na tento den zatím nemáš naplánovaná jídla.</p>}
              </div>
              <Button className="outline-button" onClick={() => { setActivePage("meals"); openFoodSearch(); }}><Icon name="plus" size={17} /> Přidat jídlo</Button>
            </article>
          </div>
        </section>

        <section className="ai-banner">
          <span className="ai-symbol"><Icon name="sparkles" size={23} /></span>
          <div><span className="section-label">FITPLANNER AI</span><h3>Potřebuješ upravit svůj plán?</h3><p>Řekni asistentovi, co se změnilo. Trénink i jídelníček přizpůsobí během pár vteřin.</p></div>
          <Button className="ai-button" onClick={() => setAssistantOpen(true)}>Otevřít asistenta <Icon name="arrow" size={16} /></Button>
        </section>
        </>}

        {activePage === "workouts" && (
          <section className="page-content">
            <div className="page-toolbar">
              <div className="segmented">
                <Button className={workoutTab === "plan" ? "selected" : ""} onClick={() => { setWorkoutTab("plan"); setSelectedWorkout(null); }}>Týdenní plán</Button>
                <Button className={workoutTab === "history" ? "selected" : ""} onClick={() => { setWorkoutTab("history"); setSelectedWorkout(null); }}>Historie</Button>
                <Button className={workoutTab === "library" ? "selected" : ""} onClick={() => { setWorkoutTab("library"); setSelectedWorkout(null); setSelectedExercise(null); }}>Knihovna cviků</Button>
              </div>
              <Button className="accent-button" onClick={() => setNewWorkoutOpen(true)}><Icon name="plus" size={17} /> Nový trénink</Button>
            </div>

            {selectedWorkout ? (
              <div className="workout-detail">
                <Button className="back-button" onClick={() => setSelectedWorkout(null)}><Icon name="arrow" size={16} /> Zpět na {workoutTab === "history" ? "historii" : "plán"}</Button>
                <article className="panel workout-detail-hero">
                  <div className="detail-day">{selectedWorkout.day}</div>
                  <div>
                    <span className="section-label">{selectedWorkout.state.toUpperCase()}</span>
                    <h2>{selectedWorkout.title}</h2>
                    <p>{selectedWorkout.focus}</p>
                  </div>
                  <div className="detail-stats"><span><Icon name="clock" size={16} />{selectedWorkout.meta.split(" · ")[1]}</span><span><Icon name="dumbbell" size={16} />{selectedWorkout.exercises.length} cviků</span></div>
                </article>
                <article className="panel workout-exercises-panel">
                  <div className="panel-heading">
                    <div><span className="section-label">PRŮBĚH TRÉNINKU</span><h2>Seznam cviků</h2></div>
                    <span className="exercise-count">{selectedWorkout.exercises.length} položek</span>
                  </div>
                  {selectedWorkout.exercises.length ? (
                    <div className="detail-exercise-list">
                      {selectedWorkout.exercises.map((exercise, index) => (
                        <div className="detail-exercise" key={exercise.exerciseId}>
                          <span className="detail-exercise-number">{String(index + 1).padStart(2, "0")}</span>
                          <div className="detail-exercise-main">
                            <strong>{exercise.name}</strong>
                            <span>{exercise.prescription}</span>
                            {exercise.muscles.length > 0 && <p>{exercise.muscles.join(" · ")}</p>}
                            <button className="howto-toggle" onClick={() => toggleHowTo(exercise.exerciseId)} type="button">{openHowTo === exercise.exerciseId ? "Skrýt postup" : "Jak cvik provést"}</button>
                            {openHowTo === exercise.exerciseId && <p className="howto-text">{howTo[exercise.exerciseId] ?? "Načítám popis…"}</p>}
                          </div>
                          {exercise.rest && <span className="rest-pill"><Icon name="clock" size={14} /> Pauza {exercise.rest}</span>}
                        </div>
                      ))}
                    </div>
                  ) : (
                    <div className="empty-workout"><span className="metric-icon purple"><Icon name="dumbbell" /></span><h3>Trénink zatím nemá cviky</h3><p>Vyber cviky z knihovny a sestav si vlastní trénink.</p><Button className="outline-small" onClick={() => { setWorkoutTab("library"); setSelectedWorkout(null); setSelectedExercise(null); }}>Otevřít knihovnu cviků</Button></div>
                  )}
                </article>
              </div>
            ) : workoutTab === "plan" ? (
              <>
                <div className="plan-overview panel">
                  <div>
                    <span className="section-label">AKTUÁLNÍ PROGRAM</span>
                    <h2>{plan ? `Týdenní plán · ${plan.setupTitle}` : "Zatím bez plánu"}</h2>
                    <p>{plan
                      ? `${plan.daysPerWeek} ${plural(plan.daysPerWeek, "trénink", "tréninky", "tréninků")} týdně · ${levelLabels[plan.level]} · ${plan.workoutMinutes} min · ${goalLabels[plan.goal]}`
                      : "Plán se sestaví podle tvého nastavení cíle, úrovně, délky tréninku a vybavení."}</p>
                    {planError && <p role="alert">{planError}</p>}
                  </div>
                  <Button className="accent-button" disabled={planGenerating} onClick={generatePlan}><Icon name="sparkles" size={17} /> {planGenerating ? "Vytvářím…" : plan ? "Přegenerovat plán" : "Vytvořit plán"}</Button>
                </div>
                <div className="workout-days-grid">
                  {workouts.map((workout, index) => (
                    <article className={`workout-day-card ${workout.tone}`} key={`${workout.day}-${workout.title}-${index}`}>
                      <div className="workout-card-top"><span className="day-tile">{workout.day}</span><span className="state-pill">{workout.state}</span></div>
                      <h3>{workout.title}</h3><p>{workout.meta}</p>
                      <div className="muscle-visual"><Icon name="dumbbell" size={32} /></div>
                      <Button className="card-link" onClick={() => setSelectedWorkout(workout)}>{workout.tone === "today" ? "Otevřít trénink" : "Zobrazit detail"} <Icon name="arrow" size={15} /></Button>
                    </article>
                  ))}
                </div>
                <div className="panel exercise-library">
                  <div className="panel-heading">
                    <div><span className="section-label">RYCHLÝ PŘEHLED</span><h2>Poslední tréninky</h2></div>
                    <Button className="ghost-button" onClick={() => setWorkoutTab("history")}>Celá historie <Icon name="arrow" size={16} /></Button>
                  </div>
                  <div className="history-table">
                    <div className="history-head"><span>Trénink</span><span>Datum</span><span>Objem</span><span>Trvání</span><span>Hodnocení</span></div>
                    {[
                      ["Hrudník & triceps", "14. října", "6 840 kg", "58 min", "Skvělý"],
                      ["Nohy & core", "11. října", "9 240 kg", "72 min", "Dobrý"],
                      ["Záda & biceps", "9. října", "7 120 kg", "64 min", "Skvělý"],
                    ].map((row) => <Button className="history-row history-row-button" key={row[1]} onClick={() => openHistoryWorkout(row[0])}>{row.map((cell) => <span key={cell}>{cell}</span>)}</Button>)}
                  </div>
                </div>
              </>
            ) : workoutTab === "history" ? (
              <article className="panel history-page">
                <div className="panel-heading"><div><span className="section-label">TVŮJ PROGRES</span><h2>Historie tréninků</h2></div><span className="history-summary">12 tréninků za posledních 30 dní</span></div>
                <div className="history-table">
                  <div className="history-head"><span>Trénink</span><span>Datum</span><span>Objem</span><span>Trvání</span><span>Hodnocení</span></div>
                  {[
                    ["Hrudník & triceps", "14. října", "6 840 kg", "58 min", "Skvělý"],
                    ["Nohy & core", "11. října", "9 240 kg", "72 min", "Dobrý"],
                    ["Záda & biceps", "9. října", "7 120 kg", "64 min", "Skvělý"],
                    ["Ramena & ruce", "6. října", "4 980 kg", "61 min", "Dobrý"],
                    ["Hrudník & triceps", "3. října", "6 520 kg", "56 min", "Skvělý"],
                    ["Nohy & core", "30. září", "8 940 kg", "69 min", "Dobrý"],
                  ].map((row) => <Button className="history-row history-row-button" key={`${row[0]}-${row[1]}`} onClick={() => openHistoryWorkout(row[0])}>{row.map((cell) => <span key={cell}>{cell}</span>)}</Button>)}
                </div>
              </article>
            ) : selectedExercise ? (
              <div className="workout-detail">
                <Button className="back-button" onClick={() => setSelectedExercise(null)}><Icon name="arrow" size={16} /> Zpět do knihovny</Button>
                <article className="panel exercise-detail">
                  <span className="section-label">{(selectedExercise.category?.name ?? "Cvik").toLocaleUpperCase("cs")}</span>
                  <h2>{selectedExercise.name}</h2>
                  <div className="exercise-facts">
                    <div><h3>Hlavní svaly</h3><NameTags items={selectedExercise.muscles} empty="—" /></div>
                    <div><h3>Vedlejší svaly</h3><NameTags items={selectedExercise.musclesSecondary} empty="—" /></div>
                    <div><h3>Vybavení</h3><NameTags items={selectedExercise.equipment} empty="—" /></div>
                  </div>
                  <div className="exercise-description">
                    <h3>Popis</h3>
                    {exerciseDetailLoading ? <p role="status">Načítám popis…</p> : libraryError ? <p className="text-red-700" role="alert">{libraryError}</p> : selectedExercise.description ? selectedExercise.description.split("\n").map((line, index) => <p key={index}>{line}</p>) : <p>Cvik nemá popis.</p>}
                    <small>Zdroj popisu: katalog wger.</small>
                  </div>
                </article>
              </div>
            ) : (
              <article className="panel library-page">
                <div className="library-header">
                  <div><span className="section-label">DATABÁZE CVIKŮ</span><h2>Knihovna cviků</h2><p>Katalog cviků s filtrem podle partie, svalu a vybavení.</p></div>
                  <label className="library-search"><Icon name="search" size={17} /><input aria-label="Hledat cvik" onChange={(event) => setLibraryQuery(event.target.value)} placeholder="Hledat cvik…" value={libraryQuery} /></label>
                </div>
                <div className="library-filters">
                  <select aria-label="Partie" onChange={(event) => changeLibraryFilter(setLibraryCategory, event.target.value)} value={libraryCategory ?? ""}>
                    <option value="">Všechny partie</option>
                    {exerciseFilters?.categories.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
                  </select>
                  <select aria-label="Sval" onChange={(event) => changeLibraryFilter(setLibraryMuscle, event.target.value)} value={libraryMuscle ?? ""}>
                    <option value="">Všechny svaly</option>
                    {exerciseFilters?.muscles.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
                  </select>
                  <select aria-label="Vybavení" onChange={(event) => changeLibraryFilter(setLibraryEquipment, event.target.value)} value={libraryEquipment ?? ""}>
                    <option value="">Všechno vybavení</option>
                    {exerciseFilters?.equipment.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
                  </select>
                </div>
                {libraryError && <div className="library-status text-red-700" role="alert">{libraryError}</div>}
                {libraryLoading && !libraryResult && <div className="library-status" role="status">Načítám cviky…</div>}
                {libraryResult && (
                  <>
                    <div className="library-grid" aria-busy={libraryLoading}>
                      {libraryResult.items.map((exercise) => (
                        <article className="library-card" key={exercise.id}>
                          <span className="library-icon"><Icon name="dumbbell" size={21} /></span>
                          <div>
                            <h3>{exercise.name}</h3>
                            <span>{exercise.category?.name ?? "Bez partie"}</span>
                            <p>{exercise.muscles.length ? exercise.muscles.map((muscle) => muscle.name).join(", ") : "Bez určených svalů"}</p>
                            <NameTags items={exercise.equipment} />
                            <Button className="card-link" onClick={() => openExercise(exercise)}>Zobrazit detail <Icon name="arrow" size={15} /></Button>
                          </div>
                        </article>
                      ))}
                    </div>
                    {!libraryResult.items.length && !libraryLoading && <div className="library-status">Žádný cvik neodpovídá hledání.</div>}
                    <div className="library-pager">
                      <span>{libraryResult.total ? `${libraryResult.page * libraryResult.size + 1}–${Math.min((libraryResult.page + 1) * libraryResult.size, libraryResult.total)} z ${libraryResult.total} cviků` : "0 cviků"}</span>
                      <div>
                        <Button className="outline-small" disabled={libraryPage === 0 || libraryLoading} onClick={() => setLibraryPage((page) => Math.max(0, page - 1))}>Předchozí</Button>
                        <Button className="outline-small" disabled={(libraryResult.page + 1) * libraryResult.size >= libraryResult.total || libraryLoading} onClick={() => setLibraryPage((page) => page + 1)}>Další</Button>
                      </div>
                    </div>
                  </>
                )}
              </article>
            )}
          </section>
        )}

        {activePage === "meals" && (
          <section className="page-content">
            <div className="meal-page-grid">
              <div>
                <div className="week-strip compact-week" aria-label="Výběr dne jídelníčku">
                  {week.map((item) => (
                    <Button className={`day-button ${selectedDay === item.isoDate ? "selected" : ""}`} key={item.isoDate} onClick={() => { setSelectedDay(item.isoDate); setSelectedMeal(null); }}>
                      <span>{item.day}</span><strong>{item.date}</strong>
                    </Button>
                  ))}
                </div>
                {selectedMeal ? (
                  <article className="panel meal-detail-panel">
                    <Button className="back-button" onClick={() => setSelectedMeal(null)}><Icon name="arrow" size={16} /> Zpět na jídelníček</Button>
                    <div className="meal-detail-hero">
                      <span className="meal-detail-icon"><Icon name="food" size={25} /></span>
                      <div><span className="section-label">{selectedMeal.time} · {mealTypeLabels[selectedMeal.mealType].toLocaleUpperCase("cs-CZ")}</span><h2>{selectedMeal.foodName}</h2><p>{selectedMeal.brand || "Open Food Facts"} · porce {selectedMeal.amountGrams} g</p></div>
                      <strong>{Math.round(selectedMeal.kcal)} <small>kcal</small></strong>
                    </div>
                    <div className="meal-nutrition-grid">
                      {[["Bílkoviny", selectedMeal.proteinG, "protein"], ["Sacharidy", selectedMeal.carbsG, "carbs"], ["Tuky", selectedMeal.fatG, "fats"]].map((macro) => (
                        <div key={macro[0]}><i className={String(macro[2])} /><span>{macro[0]}</span><strong>{Number(macro[1]).toFixed(1)} g</strong></div>
                      ))}
                    </div>
                    <div className="ingredient-section"><span className="section-label">SLOŽENÍ JÍDLA</span><h3>Ingredience</h3><div><span><Icon name="check" size={14} />{selectedMeal.amountGrams} g {selectedMeal.foodName}</span></div></div>
                    <Button className="outline-small mt-5" onClick={() => removeMeal(selectedMeal.id)}>Odebrat z jídelníčku</Button>
                  </article>
                ) : (
                  <article className="panel daily-meals">
                    <div className="panel-heading">
                      <div><span className="section-label">{dateLabel} {selectedDateLabel}</span><h2>{selectedDay === today ? "Dnešní jídla" : "Naplánovaná jídla"}</h2></div>
                      <Button className="accent-button" onClick={openFoodSearch}><Icon name="plus" size={16} /> Přidat jídlo</Button>
                    </div>
                    {mealError && <p className="no-food-results text-red-700" role="alert">{mealError}</p>}
                    {mealLoading && <p className="no-food-results" role="status">Načítám jídelníček…</p>}
                    {!mealLoading && dayMeals.map((meal, index) => (
                      <Button className="meal-detail-row meal-detail-button" key={meal.id} onClick={() => setSelectedMeal(meal)}>
                        <span className={`meal-icon meal-${index % 4}`}><Icon name="food" /></span>
                        <span className="meal-main"><span>{meal.time} · {mealTypeLabels[meal.mealType]}</span><strong>{meal.foodName}</strong><small>{meal.amountGrams} g{meal.brand ? ` · ${meal.brand}` : ""}</small></span>
                        <span className="meal-macros"><strong>{Math.round(meal.kcal)} kcal</strong><small>B {meal.proteinG} g · S {meal.carbsG} g · T {meal.fatG} g</small></span>
                        <span className="row-arrow"><Icon name="arrow" size={17} /></span>
                      </Button>
                    ))}
                    {!mealLoading && !dayMeals.length && !mealError && <p className="no-food-results">Na tento den zatím nemáš naplánovaná jídla.</p>}
                  </article>
                )}
              </div>
              <aside className="meal-sidebar">
                <article className="panel goal-card">
                  <span className="section-label">DENNÍ CÍL</span><h2>2 600 kcal</h2>
                  <div className="goal-progress"><i /></div>
                  <div className="goal-numbers"><span><strong>{Math.round(dayNutrition.kcal)}</strong> naplánováno</span><span><strong>{Math.max(0, Math.round(2600 - dayNutrition.kcal))}</strong> zbývá</span></div>
                  {[
                    ["Bílkoviny", dayNutrition.protein, 160, "protein"],
                    ["Sacharidy", dayNutrition.carbs, 300, "carbs"],
                    ["Tuky", dayNutrition.fat, 75, "fats"],
                  ].map((macro) => <div className="macro-progress" key={macro[0]}><span>{macro[0]}<strong>{Number(macro[1]).toFixed(1)} / {macro[2]} g</strong></span><div><i className={String(macro[3])} style={{ width: `${Math.min(100, Number(macro[1]) / Number(macro[2]) * 100)}%` }} /></div></div>)}
                </article>
                <article className="panel food-search-card">
                  <span className="metric-icon orange"><Icon name="search" /></span>
                  <h3>Databáze potravin</h3>
                  <p>Vyhledej potravinu a přidej ji do jídelníčku včetně nutričních hodnot.</p>
                  <Button className="outline-button" onClick={openFoodSearch}><Icon name="search" size={16} /> Vyhledat potravinu</Button>
                  <small>Data poskytuje OpenFoodFacts</small>
                </article>
              </aside>
            </div>
          </section>
        )}

        {activePage === "stats" && <Statistics />}

        {activePage === "ai" && (
          <section className="page-content ai-page">
            <div className="ai-workspace">
              <div className="ai-conversation panel">
                <div className="conversation-title"><span className="ai-symbol"><Icon name="sparkles" size={21} /></span><div><strong>FitPlanner AI</strong><small><i /> Připraven upravit tvůj plán</small></div><Button className="more-button">•••</Button></div>
                <div className="conversation-body">
                  <div className="assistant-chat-row"><span className="bot-avatar"><Icon name="bot" size={18} /></span><div className="chat-bubble">Ahoj Jane, s čím ti dnes můžu pomoct? Můžu upravit tréninkový plán, jídelníček nebo analyzovat tvůj progres.</div></div>
                  {aiReply && <div className="user-chat-row"><div className="chat-bubble">{aiReply}</div><span className="avatar">JN</span></div>}
                </div>
                <form className="ai-compose" onSubmit={(event) => { event.preventDefault(); sendAiCommand(); }}>
                  <input aria-label="Zpráva pro AI asistenta" value={aiText} onChange={(event) => setAiText(event.target.value)} placeholder="Napiš například: Tento týden můžu cvičit jen 3 dny…" />
                  <Button className="send-button" type="submit"><Icon name="arrow" size={18} /></Button>
                </form>
                <small className="ai-disclaimer">AI může dělat chyby. Důležité změny plánu si vždy zkontroluj.</small>
              </div>
              <aside className="ai-tools">
                <article className="panel">
                  <span className="section-label">RYCHLÉ AKCE</span>
                  <div className="quick-actions">
                    {[
                      ["dumbbell", "Upravit trénink", "Změnit dny nebo cviky", "Tento týden můžu cvičit jen pondělí, středu a pátek."],
                      ["food", "Upravit jídelníček", "Nahradit jídlo nebo surovinu", "Nemám kuřecí maso, nahraď ho v dnešním obědě."],
                      ["chart", "Analyzovat progres", "Shrnutí výkonů a trendů", "Jak se změnil můj bench press za poslední měsíc?"],
                    ].map((action) => <Button className="quick-action" key={action[1]} onClick={() => setAiText(action[3])}><span className="metric-icon purple"><Icon name={action[0] as IconName} /></span><span><strong>{action[1]}</strong><small>{action[2]}</small></span><Icon name="arrow" size={16} /></Button>)}
                  </div>
                </article>
                <article className="panel recent-changes"><span className="section-label">POSLEDNÍ ZMĚNY</span><h3>Historie asistenta</h3><div><i className="success-icon"><Icon name="check" size={13} /></i><span><strong>Přesunutý trénink</strong><small>Pondělí → úterý · před 2 dny</small></span></div><div><i className="success-icon"><Icon name="check" size={13} /></i><span><strong>Upravená snídaně</strong><small>−120 kcal · před 4 dny</small></span></div></article>
              </aside>
            </div>
          </section>
        )}

        {activePage === "settings" && (
          <section className="page-content settings-page">
            <div className="settings-layout">
              <nav className="settings-nav" aria-label="Navigace nastavení">
                {[
                  ["profile", "user", "Osobní údaje"],
                  ["goals", "activity", "Cíle a plán"],
                  ["nutrition", "food", "Stravování"],
                  ["notifications", "calendar", "Oznámení"],
                ].map((item) => (
                  <Button className={settingsTab === item[0] ? "active" : ""} key={item[0]} onClick={() => setSettingsTab(item[0])}>
                    <Icon name={item[1] as IconName} size={18} /><span>{item[2]}</span><Icon name="arrow" size={15} />
                  </Button>
                ))}
              </nav>

              <div className="settings-content">
                <article className="panel mb-4">
                  <div className="flex flex-wrap items-center justify-between gap-4">
                    <div><h2 className="text-lg">Vzhled aplikace</h2><p className="mt-1 text-sm text-slate-600">Světlý nebo tmavý režim pro všechny stránky.</p></div>
                    <div className="segmented" role="group" aria-label="Vzhled aplikace">
                      {([{ value: "light", label: "Light · Světlý" }, { value: "dark", label: "Dark · Tmavý" }] as const).map((option) => (
                        <button type="button" key={option.value} aria-pressed={theme === option.value} onClick={() => changeTheme(option.value)}
                          className={`min-h-11! text-sm! ${theme === option.value ? "selected" : ""}`}>{option.label}</button>
                      ))}
                    </div>
                  </div>
                  <p className="mt-3 text-sm text-slate-600" role="status">{themeMessage || "Volba vzhledu se ukládá automaticky v tomto prohlížeči."}</p>
                </article>
                {settingsTab === "profile" && (
                  <AutoSettingsPanel section="profile">
                    <div className="settings-heading"><div><h2>Osobní údaje</h2><p>Tyto údaje používáme k výpočtu tvého plánu a doporučení.</p></div></div>
                    <div className="profile-editor">
                      <span className="settings-avatar">JN</span>
                      <div><strong>Profilová fotografie</strong><small>PNG nebo JPG, maximálně 5 MB</small></div>
                      <Button className="outline-small">Změnit fotografii</Button>
                    </div>
                    <div className="form-grid">
                      <label><span>Jméno</span><input defaultValue="Jan" /></label>
                      <label><span>Příjmení</span><input defaultValue="Novák" /></label>
                      <label className="form-wide"><span>E-mailová adresa</span><input defaultValue="jan.novak@example.com" type="email" /></label>
                      <label><span>Datum narození</span><input defaultValue="1996-04-12" type="date" /></label>
                      <label><span>Pohlaví</span><select defaultValue="male"><option value="male">Muž</option><option value="female">Žena</option><option value="other">Jiné</option></select></label>
                      <label><span>Výška</span><div className="unit-input"><input defaultValue="184" inputMode="numeric" /><small>cm</small></div></label>
                      <label><span>Aktuální hmotnost</span><div className="unit-input"><input defaultValue="82.4" inputMode="decimal" /><small>kg</small></div></label>
                    </div>
                  </AutoSettingsPanel>
                )}

                {settingsTab === "goals" && authSession && <GoalsSettings token={authSession.token} onUnauthorized={signOut} />}

                {settingsTab === "nutrition" && (
                  <AutoSettingsPanel section="nutrition">
                    <div className="settings-heading"><div><h2>Stravovací preference</h2><p>Pomoz nám sestavit jídelníček, který ti opravdu vyhovuje.</p></div></div>
                    <div className="nutrition-target">
                      <span className="metric-icon orange"><Icon name="food" /></span>
                      <div><strong>Automaticky vypočítaný denní cíl</strong><small>Podle cíle, hmotnosti a aktivity</small></div>
                      <strong>2 600 kcal</strong>
                    </div>
                    <div className="form-grid settings-form-gap">
                      <label><span>Typ stravování</span><select defaultValue="standard"><option value="standard">Bez omezení</option><option>Vegetariánské</option><option>Veganské</option><option>Low carb</option></select></label>
                      <label><span>Počet jídel denně</span><select defaultValue="5"><option>3</option><option>4</option><option>5</option><option>6</option></select></label>
                      <label className="form-wide"><span>Alergie a potraviny, kterým se chceš vyhnout</span><input placeholder="Např. arašídy, laktóza…" /></label>
                    </div>
                    <fieldset className="choice-section equipment">
                      <legend>Preferované zdroje bílkovin</legend>
                      <div className="chip-options">{["Kuřecí maso", "Ryby", "Hovězí maso", "Vejce", "Mléčné výrobky", "Luštěniny"].map((item, index) => <label key={item}><input defaultChecked={[0, 1, 3, 4].includes(index)} type="checkbox" /><span><Icon name="check" size={12} />{item}</span></label>)}</div>
                    </fieldset>
                  </AutoSettingsPanel>
                )}

                {settingsTab === "notifications" && (
                  <AutoSettingsPanel section="notifications">
                    <div className="settings-heading"><div><h2>Oznámení</h2><p>Vyber si, co a kdy ti má FitPlanner připomenout.</p></div></div>
                    <div className="toggle-list">
                      {[
                        ["Připomenutí tréninku", "Upozornění 60 minut před naplánovaným tréninkem", true],
                        ["Denní přehled jídelníčku", "Ranní souhrn dnešních jídel a nutričních cílů", true],
                        ["Týdenní vyhodnocení", "Souhrn progresu každou neděli večer", true],
                        ["Tipy od AI asistenta", "Personalizovaná doporučení podle tvých výsledků", false],
                        ["Novinky a aktualizace", "Informace o nových funkcích aplikace", false],
                      ].map((setting) => <label className="toggle-row" key={String(setting[0])}><span><strong>{setting[0]}</strong><small>{setting[1]}</small></span><input defaultChecked={setting[2] as boolean} type="checkbox" /><i /></label>)}
                    </div>
                    <div className="quiet-hours">
                      <span className="metric-icon purple"><Icon name="clock" /></span>
                      <div><strong>Klidový režim</strong><small>Neposílat upozornění mezi</small></div>
                      <select defaultValue="22:00"><option>21:00</option><option>22:00</option><option>23:00</option></select>
                      <span>—</span>
                      <select defaultValue="07:00"><option>06:00</option><option>07:00</option><option>08:00</option></select>
                    </div>
                  </AutoSettingsPanel>
                )}

              </div>
            </div>
          </section>
        )}
      </main>

      {newWorkoutOpen && (
        <div className="modal-overlay" onClick={() => setNewWorkoutOpen(false)}>
          <form className="workout-modal" onClick={(event) => event.stopPropagation()} onSubmit={(event) => { event.preventDefault(); createWorkout(); }}>
            <div className="modal-head"><div><span className="section-label">VLASTNÍ PLÁN</span><h2>Nový trénink</h2></div><Button className="close-button" onClick={() => setNewWorkoutOpen(false)}>×</Button></div>
            <p className="modal-description">Pojmenuj nový trénink a zařaď ho do svého týdenního plánu.</p>
            <label className="modal-field"><span>Název tréninku</span><input autoFocus onChange={(event) => setNewWorkoutName(event.target.value)} placeholder="Např. Full body" required value={newWorkoutName} /></label>
            <div className="modal-field-row">
              <label className="modal-field"><span>Den</span><select onChange={(event) => setNewWorkoutDay(event.target.value)} value={newWorkoutDay}>{week.map((item) => <option key={item.day}>{item.day}</option>)}</select></label>
              <label className="modal-field"><span>Zaměření</span><input onChange={(event) => setNewWorkoutFocus(event.target.value)} placeholder="Síla, kondice…" value={newWorkoutFocus} /></label>
            </div>
            <div className="modal-actions"><Button className="outline-small" onClick={() => setNewWorkoutOpen(false)}>Zrušit</Button><Button className="accent-button" type="submit"><Icon name="plus" size={16} /> Vytvořit trénink</Button></div>
          </form>
        </div>
      )}

      {addMealOpen && (
        <div className="modal-overlay" onClick={() => setAddMealOpen(false)}>
          <form className="workout-modal" onClick={(event) => event.stopPropagation()} onSubmit={(event) => { event.preventDefault(); createMeal(); }}>
            <div className="modal-head"><div><span className="section-label">{dateLabel} {selectedDateLabel}</span><h2>Přidat jídlo</h2></div><Button className="close-button" onClick={() => { setAddMealOpen(false); setSelectedFood(null); }}>×</Button></div>
            <p className="modal-description">Nutriční hodnoty se vypočítají z databáze potravin podle zadané velikosti porce.</p>
            <div className="modal-field-row meal-form-row">
              <label className="modal-field"><span>Typ jídla</span><select onChange={(event) => setNewMealType(event.target.value as MealType)} value={newMealType}><option value="BREAKFAST">Snídaně</option><option value="SNACK">Svačina</option><option value="LUNCH">Oběd</option><option value="DINNER">Večeře</option></select></label>
              <label className="modal-field"><span>Čas</span><input onChange={(event) => setNewMealTime(event.target.value)} type="time" value={newMealTime} /></label>
            </div>
            <div className="modal-field meal-name-field"><span>Potravina</span><strong>{selectedFoodResult?.name}</strong>
              {foodDetailLoading
                ? <small>Načítám nutriční údaje…</small>
                : selectedFood
                  ? <small>{selectedFood.brand || "Open Food Facts"} · na 100 g: {selectedFood.kcal} kcal, B {selectedFood.proteinG} g, S {selectedFood.carbsG} g, T {selectedFood.fatG} g</small>
                  : <small>Nutriční údaje nejsou dostupné.</small>}
            </div>
            <label className="modal-field meal-name-field"><span>Velikost porce (g)</span><input autoFocus min="1" max="5000" onChange={(event) => setNewMealAmount(event.target.value)} required step="0.1" type="number" value={newMealAmount} /></label>
            {mealError && <p className="no-food-results text-red-700" role="alert">{mealError}</p>}
            <div className="modal-actions"><Button className="outline-small" onClick={() => { setAddMealOpen(false); setSelectedFood(null); setSelectedFoodResult(null); }}>Zrušit</Button><Button className="accent-button" disabled={mealSubmitting || foodDetailLoading || !selectedFood} type="submit">{mealSubmitting ? "Ukládám…" : <><Icon name="plus" size={16} /> Přidat do jídelníčku</>}</Button></div>
          </form>
        </div>
      )}

      {foodDatabaseOpen && (
        <div className="modal-overlay" onClick={() => setFoodDatabaseOpen(false)}>
          <div className="workout-modal food-database-modal" onClick={(event) => event.stopPropagation()}>
            <div className="modal-head"><div><span className="section-label">NUTRIČNÍ HODNOTY</span><h2>Databáze potravin</h2></div><Button className="close-button" onClick={() => setFoodDatabaseOpen(false)}>×</Button></div>
            <form className="database-search" onSubmit={(event) => { event.preventDefault(); setSubmittedFoodQuery(foodQuery); setFoodSearchRevision((revision) => revision + 1); }}>
              <Icon name="search" size={18} />
              <input autoFocus aria-label="Hledat v databázi potravin" onChange={(event) => setFoodQuery(event.target.value)} placeholder="Hledat potravinu…" value={foodQuery} />
              <Button className="food-add-button" disabled={foodLoading} type="submit">Hledat</Button>
            </form>
            <div className="food-results">
              {foodLoading && <div className="no-food-results" role="status">Hledám potraviny…</div>}
              {foodError && <div className="no-food-results text-red-700" role="alert">{foodError}</div>}
              {!foodLoading && !foodError && foods.map((food) => (
                <div className="food-result" key={food.code}>
                  <span className="meal-icon"><Icon name="food" size={18} /></span>
                  <div><strong>{food.name}</strong><small>{food.brand || "Open Food Facts"}{food.quantity ? ` · ${food.quantity}` : ""}</small></div>
                  <span><strong>OFF</strong><small>produkt</small></span>
                  <Button className="food-add-button" onClick={() => openAddMeal(food)}><Icon name="plus" size={15} /> Přidat</Button>
                </div>
              ))}
              {!foodLoading && !foodError && !foods.length && <div className="no-food-results">Žádná potravina neodpovídá hledání.</div>}
            </div>
          </div>
        </div>
      )}

      {assistantOpen && (
        <div className="assistant-overlay" onClick={() => setAssistantOpen(false)}>
          <aside className="assistant-drawer" onClick={(event) => event.stopPropagation()}>
            <div className="assistant-head">
              <span className="ai-symbol"><Icon name="sparkles" size={21} /></span>
              <div><strong>FitPlanner AI</strong><small>Online · připraven pomoci</small></div>
              <Button className="close-button" onClick={() => setAssistantOpen(false)}>×</Button>
            </div>
            <div className="assistant-body">
              <div className="ai-message">Ahoj Jane, co dnes potřebuješ upravit? Můžu změnit trénink, jídelníček nebo analyzovat tvůj progres.</div>
              {aiReply && <div className="ai-message reply">{aiReply}</div>}
              <div className="suggestions">
                <Button onClick={() => setAiText("Přesuň pondělní trénink na pátek")}>Přesunout trénink</Button>
                <Button onClick={() => setAiText("Nahraď kuřecí maso v dnešním obědě")}>Nahradit potravinu</Button>
              </div>
            </div>
            <form className="assistant-input" onSubmit={(event) => { event.preventDefault(); sendAiCommand(); }}>
              <input aria-label="Zpráva pro AI asistenta" onChange={(event) => setAiText(event.target.value)} placeholder="Napiš, co chceš změnit…" value={aiText} />
              <Button className="send-button" onClick={sendAiCommand} type="button"><Icon name="arrow" size={18} /></Button>
            </form>
          </aside>
        </div>
      )}
    </div>
  );
}

export default App;
