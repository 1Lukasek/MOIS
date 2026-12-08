import { Fragment, useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import AuthScreen from "./AuthScreen";
import AiProposalCard, { proposalStateNotes, type AiProposalState } from "./AiProposal";
import {
  ApiError,
  applyAiProposal,
  createMeal as createMealRequest,
  deleteMeal as deleteMealRequest,
  getExercise,
  getExerciseFilters,
  getAiStatus,
  getFood,
  getGoals,
  getMeals,
  getNutritionTargets,
  saveGoals,
  searchExercises,
  searchFoods,
  sendAiMessage,
  type AiHistoryMessage,
  type AiProposedAction,
  type AuthSession,
  type ExerciseDetail,
  type ExerciseFilters,
  type ExerciseSummary,
  type Food,
  type FoodSearchResult,
  type MealEntry,
  type MealType,
  type NutritionTargets,
  type PageResponse,
  type PlanExercise,
  type TrainingPlan,
} from "./api";
import { Button, Icon, type IconName } from "./ui";
import { GoalsFields, defaultGoals, goalLabels, levelLabels, toDraft, toGoals, type GoalsDraft } from "./goals";
import { ConfirmModal, ExerciseModal, NewPlanModal, SavePlanModal, SetsModal, WorkoutModal } from "./PlanModals";
import DietSettings from "./DietSettings";
import MealPlanPanel from "./MealPlanPanel";
import PersonalSettings from "./PersonalSettings";
import AccountSettings from "./AccountSettings";
import { useDayProgress, useTrainingPlan } from "./plans";
import { useHistory } from "./history";
import { HistoryTable, historyDate, volumeLabel, weekdayShort } from "./HistoryTable";
import { LoggedSetsInfo, TimedRating, TimedTargetInfo } from "./sets";
import Statistics from "./Statistics";
import type { Effort, LoggedSet, PersonalBest } from "./api";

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

type WeekDay = { day: string; date: number; isoDate: string };

function addDays(isoDate: string, days: number): string {
  const date = new Date(`${isoDate}T12:00:00`);
  date.setDate(date.getDate() + days);
  return localDateString(date);
}

function mondayOf(isoDate: string): string {
  const date = new Date(`${isoDate}T12:00:00`);
  return addDays(isoDate, -((date.getDay() + 6) % 7));
}

/** Monday-to-Sunday strip for the week that starts on `mondayIso`. */
function weekDays(mondayIso: string): WeekDay[] {
  return Array.from({ length: 7 }, (_, index) => {
    const isoDate = addDays(mondayIso, index);
    const date = new Date(`${isoDate}T12:00:00`);
    return {
      day: new Intl.DateTimeFormat("cs-CZ", { weekday: "short" })
        .format(date)
        .replace(/\.$/, "")
        .toLocaleUpperCase("cs-CZ"),
      date: date.getDate(),
      isoDate,
    };
  });
}

function weekdayNumber(isoDate: string): number {
  return (new Date(`${isoDate}T12:00:00`).getDay() + 6) % 7 + 1;
}

const today = localDateString(new Date());
const todayWeekday = ((new Date().getDay() + 6) % 7) + 1;
const lockedWorkoutNote = "Dnešní trénink je rozcvičený, proto je zamčený. Odemkneš ho odebráním odškrtnutí.";
const mealTypeLabels: Record<MealType, string> = {
  BREAKFAST: "Snídaně",
  SNACK: "Svačina",
  LUNCH: "Oběd",
  DINNER: "Večeře",
};

type WorkoutExercise = {
  item: PlanExercise;
  prescription: string;
  rest: string;
};

type Workout = {
  id: number;
  weekday: number;
  minutes: number;
  sets: number;
  locked: boolean;
  day: string;
  title: string;
  meta: string;
  state: string;
  tone: string;
  focus: string;
  ownFocus: string;
  exercises: WorkoutExercise[];
};

type PlanDialog =
  | { kind: "new-plan" }
  | { kind: "delete-plan" }
  | { kind: "save-plan" }
  | { kind: "delete-record"; id: number; title: string; date: string }
  | { kind: "sets"; item: PlanExercise; date: string; current: LoggedSet[]; effort: Effort | null }
  | { kind: "workout"; workout: Workout | null }
  | { kind: "delete-workout"; workout: Workout }
  | { kind: "add-exercise"; exercise: ExerciseSummary }
  | { kind: "edit-exercise"; workout: Workout; exercise: WorkoutExercise }
  | { kind: "untick"; item: PlanExercise }
  | { kind: "unlock"; title: string };

/** Czech plural: 1 cvik, 2-4 cviky, 5 and more cviků. */
function plural(count: number, one: string, few: string, many: string): string {
  if (count === 1) return one;
  return count >= 2 && count <= 4 ? few : many;
}

/** Only exercises with reps have sets to log, timed ones and cardio don't. */
function isRepBased(exercise: PlanExercise): boolean {
  return exercise.role === "MAIN" || exercise.role === "ACCESSORY";
}

function formatPrescription(exercise: PlanExercise): string {
  if (exercise.role === "CARDIO") return `${Math.round((exercise.durationSeconds ?? 0) / 60)} min`;
  const sets = `${exercise.sets} ${plural(exercise.sets, "série", "série", "sérií")}`;
  if (exercise.role === "TIMED") return `${sets} · ${exercise.durationSeconds} s`;
  const reps = exercise.repsMin === exercise.repsMax ? exercise.repsMin : `${exercise.repsMin}–${exercise.repsMax}`;
  return `${sets} · ${reps} opakování`;
}

/** Workouts of the plan by weekday, several can share one day; within a day in the order they were added. */
function toWorkouts(plan: TrainingPlan, days: WeekDay[]): Workout[] {
  return [...plan.days].sort((a, b) => a.weekday - b.weekday || a.index - b.index).map((day) => {
    const date = days[day.weekday - 1];
    const isToday = date.isoDate === today;
    const muscles = [...new Set(day.exercises.flatMap((exercise) => exercise.muscles))].slice(0, 4);
    return {
      id: day.id,
      weekday: day.weekday,
      day: date.day,
      title: day.title,
      minutes: day.estimatedMinutes,
      sets: day.exercises.reduce((total, exercise) => total + (exercise.role === "CARDIO" ? 0 : exercise.sets), 0),
      locked: day.locked,
      meta: `${day.exercises.length} ${plural(day.exercises.length, "cvik", "cviky", "cviků")} · ${day.estimatedMinutes} min`,
      state: isToday ? "Dnes" : "Naplánováno",
      tone: isToday ? "today" : "",
      focus: day.focus ?? (muscles.length ? muscles.join(" · ") : "Zatím bez cviků"),
      ownFocus: day.focus ?? "",
      exercises: day.exercises.map((exercise) => ({
        item: exercise,
        prescription: formatPrescription(exercise),
        rest: exercise.role === "CARDIO" ? "" : `${exercise.restSeconds} s`,
      })),
    };
  });
}

/** First weekday without a workout, starting with today. */
function firstFreeWeekday(taken: number[]): number {
  for (let offset = 0; offset < 7; offset++) {
    const weekday = ((todayWeekday - 1 + offset) % 7) + 1;
    if (!taken.includes(weekday)) return weekday;
  }
  return todayWeekday;
}

/** Default name of a saved copy of the plan: what it is for and the day it is saved. */
function defaultPlanName(plan: TrainingPlan): string {
  const label = plan.goal && plan.daysPerWeek ? `${goalLabels[plan.goal]} · ${plan.daysPerWeek}× týdně` : "Vlastní plán";
  const now = new Date();
  return `${label} (${now.getDate()}. ${now.getMonth() + 1}.)`;
}

function planSummary(plan: TrainingPlan | null): string {
  if (!plan) return "Vygeneruj si plán podle svého nastavení, nebo si sestav vlastní.";
  const parts: string[] = [];
  if (plan.source === "MANUAL") parts.push("Vlastní plán");
  if (plan.daysPerWeek) parts.push(`${plan.daysPerWeek} ${plural(plan.daysPerWeek, "trénink", "tréninky", "tréninků")} týdně`);
  if (plan.level) parts.push(levelLabels[plan.level]);
  if (plan.workoutMinutes) parts.push(`${plan.workoutMinutes} min`);
  if (plan.goal) parts.push(goalLabels[plan.goal]);
  if (plan.setupTitle) parts.push(plan.setupTitle);
  if (plan.source === "MANUAL") parts.push(`${plan.days.length} ${plural(plan.days.length, "trénink", "tréninky", "tréninků")}`);
  return parts.join(" · ");
}
const libraryPageSize = 20;
const howToFailed = "Popis cviku se nepodařilo načíst.";

type Page = "dashboard" | "workouts" | "meals" | "stats" | "ai" | "settings";

/**
 * A message of the assistant chat. A proposal is what the assistant suggests to change: it is made only after the
 * user confirms it (proposalState), and proposalError says why it could not be made.
 */
type AiMessage = {
  role: "user" | "assistant";
  text: string;
  /** An error shown in the chat; it is not part of the conversation the model is given. */
  error?: boolean;
  proposal?: AiProposedAction[];
  proposalState?: AiProposalState;
  proposalError?: string;
};

/** The server keeps no conversation: the last messages go with every question, up to this many. */
const aiHistoryMessages = 8;
const aiHistoryChars = 1500;

/** What the model is told of a message: its text and, for a proposal, what the user did with it. */
function aiHistoryText(message: AiMessage): string {
  if (!message.proposal?.length || !message.proposalState) return message.text.slice(0, aiHistoryChars);
  const note = `\n[Navržené změny (${proposalStateNotes[message.proposalState]}): ${message.proposal.map((item) => item.summary).join("; ")}]`.slice(0, aiHistoryChars);
  return message.text.slice(0, aiHistoryChars - note.length) + note;
}

function aiConversation(messages: AiMessage[]): AiHistoryMessage[] {
  return messages
    .filter((message) => !message.error)
    .slice(-aiHistoryMessages)
    .map((message) => ({ role: message.role, text: aiHistoryText(message) }));
}

/** off: no key for the model, the assistant cannot answer. unknown: the status could not be read. */
type AiStatus = "checking" | "ready" | "off" | "unknown";
const aiStatusText: Record<AiStatus, string> = {
  checking: "Zjišťuji stav asistenta…",
  ready: "Připraven upravit tvůj plán",
  off: "Asistent není nastavený",
  unknown: "Stav asistenta se nepodařilo zjistit",
};
const aiDrawerStatusText: Record<AiStatus, string> = {
  checking: "Zjišťuji stav…",
  ready: "Online · připraven pomoci",
  off: "Asistent není nastavený",
  unknown: "Stav se nepodařilo zjistit",
};

/** "STŘEDA, 2. PROSINCE" for the given day. */
function overviewDateLabel(date = new Date()): string {
  const weekday = new Intl.DateTimeFormat("cs-CZ", { weekday: "long" }).format(date);
  const dayAndMonth = new Intl.DateTimeFormat("cs-CZ", { day: "numeric", month: "long" }).format(date);
  return `${weekday}, ${dayAndMonth}`.toLocaleUpperCase("cs-CZ");
}

const pageCopy: Record<Page, { eyebrow: string; title: string; subtitle: string }> = {
  dashboard: {
    eyebrow: "",
    title: "Dobré ráno, Jane",
    subtitle: "",
  },
  workouts: {
    eyebrow: "TRÉNINKOVÝ PLÁN",
    title: "Tvoje tréninky",
    subtitle: "Plán, historie a knihovna cviků.",
  },
  meals: {
    eyebrow: "JÍDELNÍČEK",
    title: "Výživa na míru",
    subtitle: "Denní cíle podle tvého profilu.",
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

function GoalsSettings({ token, onUnauthorized }: { token: string; onUnauthorized: () => void }) {
  const [draft, setDraft] = useState<GoalsDraft | null>(null);
  const [message, setMessage] = useState("");
  const [saving, setSaving] = useState(false);
  const [changes, setChanges] = useState(0);

  useEffect(() => {
    let cancelled = false;
    getGoals(token)
      .then((goals) => {
        if (cancelled) return;
        const loaded = toDraft(goals);
        setDraft(loaded);
        if (loaded === defaultGoals) setMessage("Cíle zatím nejsou uloženy, uloží se po první změně.");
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

  // Changes are saved a moment after the last one.
  useEffect(() => {
    if (!changes || !draft) return;
    const timer = window.setTimeout(() => {
      setSaving(true);
      saveGoals(token, toGoals(draft))
        .then(() => setMessage("Změny byly uloženy do tvého účtu."))
        .catch((cause: unknown) => {
          if (cause instanceof ApiError && cause.status === 401) {
            onUnauthorized();
            return;
          }
          setMessage(cause instanceof Error ? cause.message : "Cíle se nepodařilo uložit.");
        })
        .finally(() => setSaving(false));
    }, 700);
    return () => window.clearTimeout(timer);
  }, [changes]);

  if (!draft) {
    return <section className="panel settings-panel"><p role="status" className="text-sm">{message || "Načítám cíle…"}</p></section>;
  }

  return (
    <form className="panel settings-panel" onSubmit={(event) => event.preventDefault()}>
      <div className="settings-heading"><h2>Cíle a tréninkový plán</h2><p className="text-sm!">Nastav si hlavní cíl, zkušenosti a časové možnosti.</p></div>
      <GoalsFields draft={draft} onChange={(patch) => { setDraft({ ...draft, ...patch }); setChanges((count) => count + 1); setMessage(""); }} />
      <p className="mt-5 text-sm text-slate-600">Změny se ukládají automaticky do tvého účtu. Existující plány se nepřepisují, nový plán vytvoříš na stránce Tréninky.</p>
      <p role="status" className="mt-3 text-sm">{saving ? "Ukládám…" : message}</p>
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
  "[&_:is(.panel,.metric-card,.stat-card,.week-strip,.workout-day-card,.workout-modal,.assistant-drawer,.meal-plan-generator-panel)]:bg-[#211d28]!",
  "[&_:is(.plan-overview,.workout-detail-hero)]:bg-none!",
  "[&_:is(input,select,.segmented,.outline-button,.outline-small,.search-button,.icon-button,.library-card,.conversation-body,.ai-compose,.assistant-input,.database-search,.library-search,.quiet-hours)]:bg-[#2b2534]!",
  // The save bar takes the panel's colour: it needs a background only to stay readable while it sticks on phones.
  "[&_.settings-actions]:bg-[#211d28]!",
  // Unchosen chips and switched-off toggles; the chosen ones are styled by the rules for :checked.
  "[&_.chip-options_span]:bg-[#2b2534]! [&_.chip-options_span]:text-slate-300!",
  "[&_.toggle-row_input:not(:checked)+i]:bg-[#433c4e]!",
  "[&_:is(.chat-bubble,.ai-message,.segmented_button.selected,.settings-nav_button.active)]:bg-[#342b42]!",
  // The chat texts are dark grey on white by default; the user's own messages stay purple.
  "[&_:is(.chat-bubble,.ai-message)]:text-slate-100! [&_:is(.user-chat-row_.chat-bubble,.ai-message.reply)]:bg-[#5b3fa8]!",
  "[&_.ai-proposal]:bg-[#2b2534]! [&_.ai-proposal_li]:text-slate-200! [&_.ai-proposal-state.ok]:text-emerald-300! [&_.ai-proposal-state.fail]:text-red-300!",
  "[&_:is(.choice-card.selected,.chip-options_input:checked+span,.meal-nutrition-grid>div,.ingredient-section_span,.detail-stats_span,.rest-pill,.library-tag,.pick-banner,kbd)]:bg-[#342b42]!",
  "[&_.calorie-ring]:after:bg-[#211d28]!",
  // :not(.danger): these two text lists outrank the red rule below, so delete buttons must be left out of them.
  "[&_:is(h1,h2,h3,strong,input,select,.exercise-weight,.day-button,.segmented_button,.settings-nav_button,.outline-small:not(.danger),.outline-button,.choice-section_legend,.form-grid_label>span,.meal-plan-generator-controls_label,.history-row_span:first-child)]:text-slate-100!",
  "[&_:is(p,small,.subtitle,.workout-meta,.macro-list_span,.meal-main>span,.goal-numbers,.macro-progress>span,.history-row,.history-head,.text-slate-600,.text-slate-700,.sets-head,.sets-label,.modal-field>span,.detail-stats_span,.rest-pill)]:text-slate-300!",
  "[&_:is(.ghost-button,.card-link,.back-button,.section-label,.eyebrow,.detail-exercise-main>span,.row-action:not(.danger),.pick-banner,.library-card_div>span,.library-tag,.chip-options_input:checked+span)]:text-violet-300!",
  "[&_:is(.metric-icon,.meal-icon,.library-icon,.day-tile,.detail-exercise-number,.muscle-visual)]:bg-[#382c4b]!",
  "[&_:is(.metric-icon,.meal-icon,.library-icon,.day-tile,.detail-exercise-number,.muscle-visual)]:text-violet-200!",
  "[&_:is(.trend,.delta)]:bg-[#193e30]! [&_:is(.trend,.delta)]:text-emerald-200!",
  "[&_:is(.outline-small.danger,.row-action.danger,.plan-error,.modal-error)]:text-red-300! [&_.history-row_span.partial]:text-amber-300!",
  "[&_.plot-dot]:shadow-[0_0_0_2px_#211d28]! [&_.plot-tip]:bg-[#342b42]!",
  "[&_:is(.plot-grid>span,.plot-axis,.plot-tip>span,.plot-empty,.plot-goal>span)]:text-slate-300!",
  "[&_:is(.history-row-button,.meal-detail-button,.settings-nav_button:not(.active)):hover]:bg-[#2b2534]!",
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
  const [nutritionTargets, setNutritionTargets] = useState<NutritionTargets | null>(null);
  const [nutritionTargetError, setNutritionTargetError] = useState("");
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
  const [weekStart, setWeekStart] = useState(() => mondayOf(today));
  const week = useMemo(() => weekDays(weekStart), [weekStart]);
  const [assistantOpen, setAssistantOpen] = useState(false);
  const [aiText, setAiText] = useState("");
  const [aiMessages, setAiMessages] = useState<AiMessage[]>([]);
  const [aiLoading, setAiLoading] = useState(false);
  const [aiHistory, setAiHistory] = useState<string[]>([]);
  const [aiStatus, setAiStatus] = useState<AiStatus>("checking");
  const aiOff = aiStatus === "off";
  const aiToken = authSession?.token ?? null;
  // Asked whenever the assistant is opened: the key may have been added meanwhile.
  useEffect(() => {
    if (!aiToken || (activePage !== "ai" && !assistantOpen)) return;
    let current = true;
    getAiStatus(aiToken)
      .then((status) => { if (current) setAiStatus(status.configured ? "ready" : "off"); })
      .catch(() => { if (current) setAiStatus("unknown"); });
    return () => { current = false; };
  }, [aiToken, activePage, assistantOpen]);
  // The newest message or proposal is brought into view: its confirm buttons must not hide below the fold.
  const aiEndRef = useRef<HTMLDivElement>(null);
  const aiDrawerEndRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (aiMessages.length === 0 && !aiLoading) return;
    (assistantOpen ? aiDrawerEndRef : aiEndRef).current?.scrollIntoView({ block: "nearest" });
  }, [aiMessages, aiLoading, assistantOpen]);
  const [workoutTab, setWorkoutTab] = useState<"plan" | "history" | "library">("plan");
  const [selectedWorkoutId, setSelectedWorkoutId] = useState<number | null>(null);
  const [dialog, setDialog] = useState<PlanDialog | null>(null);
  const [pickTarget, setPickTarget] = useState<{ dayId: number; title: string } | null>(null);
  const [pickNotice, setPickNotice] = useState("");
  const [planNotice, setPlanNotice] = useState("");
  const [howTo, setHowTo] = useState<Record<number, string>>({});
  const [openHowTo, setOpenHowTo] = useState<number | null>(null);
  const training = useTrainingPlan(authSession?.token ?? null, activePage === "workouts" || activePage === "dashboard", signOut);
  const workoutHistory = useHistory(authSession?.token ?? null, activePage === "workouts", signOut);
  const historyRecord = workoutHistory.record;
  const recordDone = historyRecord ? historyRecord.exercises.filter((logged) => logged.done).length : 0;
  const recordSets = historyRecord
    ? historyRecord.exercises.filter((logged) => logged.done && logged.exercise.role !== "CARDIO").reduce((total, logged) => total + logged.exercise.sets, 0)
    : 0;
  const plan = training.plan;
  const workouts = useMemo(() => (plan ? toWorkouts(plan, week) : []), [plan, week]);
  const selectedWorkout = workouts.find((item) => item.id === selectedWorkoutId) ?? null;
  const setSelectedWorkout = (workout: Workout | null) => setSelectedWorkoutId(workout?.id ?? null);
  const detailDate = activePage === "workouts" && selectedWorkout ? week[selectedWorkout.weekday - 1]?.isoDate ?? null : null;
  const progressDate = detailDate ?? selectedDay;
  const dayProgress = useDayProgress(authSession?.token ?? null, activePage === "dashboard" || detailDate !== null, progressDate, plan, signOut);
  const progress = dayProgress.progress?.date === progressDate ? dayProgress.progress : null;
  const record = progress?.record ?? null;
  const dayWeekday = weekdayNumber(selectedDay);
  const dayWorkout = workouts.find((item) => item.weekday === dayWeekday) ?? null;
  const planStart = plan ? localDateString(new Date(plan.createdAt)) : null;
  const beforePlan = planStart !== null && selectedDay < planStart;
  const dashboardRecord = beforePlan ? null : record;
  const dashboardWorkout = beforePlan ? null : dayWorkout;
  const nextWorkout = workouts.find((item) => item.weekday > dayWeekday) ?? workouts[0] ?? null;
  const doneIds = new Set(progress?.doneItemIds ?? []);
  // The day's time of a timed exercise where it differs from the plan; a record keeps the time it was started with.
  const timedTarget = (itemId: number, recordSeconds?: number | null) => {
    const target = progress?.targets[itemId];
    return target && (recordSeconds === undefined || recordSeconds === target.seconds) ? target : undefined;
  };
  const shownRows = dashboardRecord
    ? dashboardRecord.exercises.map(({ exercise, sets, bests, effort, next, nextSeconds }) => ({ item: exercise, prescription: formatPrescription(exercise), rest: exercise.role === "CARDIO" ? "" : `${exercise.restSeconds} s`, sets, bests, effort, next, nextSeconds, target: timedTarget(exercise.id, exercise.durationSeconds) }))
    : (dashboardWorkout?.exercises ?? []).map((row) => {
      const target = timedTarget(row.item.id);
      const prescription = target ? formatPrescription({ ...row.item, durationSeconds: target.seconds }) : row.prescription;
      return { ...row, prescription, sets: [] as LoggedSet[], bests: [] as PersonalBest[], effort: null, next: null, nextSeconds: null, target };
    });
  const shownTitle = dashboardRecord?.title ?? dashboardWorkout?.title ?? "";
  const shownMinutes = dashboardRecord ? dashboardRecord.estimatedMinutes : dashboardWorkout?.minutes ?? 0;
  const shownSets = dashboardRecord
    ? dashboardRecord.exercises.reduce((total, { exercise }) => total + (exercise.role === "CARDIO" ? 0 : exercise.sets), 0)
    : dashboardWorkout?.sets ?? 0;
  const doneCount = shownRows.filter((row) => doneIds.has(row.item.id)).length;
  const detailFuture = detailDate !== null && detailDate > today;
  const weekPlanned = dayProgress.progress?.weekPlanned ?? 0;
  const weekCompleted = dayProgress.progress?.weekCompleted ?? 0;
  const freeWeekdays = 7 - new Set(workouts.map((item) => item.weekday)).size;
  const selectedDayName = week.find((item) => item.isoDate === selectedDay)?.day ?? "";
  const dashboardSubtitle = !training.loaded
    ? ""
    : !plan
      ? "Zatím nemáš žádný tréninkový plán."
      : beforePlan
        ? "Tenhle den plán ještě neplatil."
        : dashboardWorkout
          ? selectedDay === today
            ? `Dnes tě čeká ${dashboardWorkout.title}.`
            : `${selectedDayName} tě čeká ${dashboardWorkout.title}.`
          : selectedDay === today
            ? "Dnes máš volno."
            : "Tenhle den máš volno.";
  useEffect(() => {
    if (activePage === "workouts") void training.refresh();
  }, [activePage]);
  useEffect(() => {
    if (activePage !== "workouts" || workoutTab !== "history") workoutHistory.closeRecord();
  }, [activePage, workoutTab]);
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
  const dateLabel = selectedDayName;
  function shiftWeek(direction: -1 | 1) {
    setWeekStart((current) => addDays(current, direction * 7));
    setSelectedDay((current) => addDays(current, direction * 7));
    setSelectedMeal(null);
  }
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
  const calorieGoal = nutritionTargets?.kcal ?? null;
  const calorieProgress = calorieGoal
    ? Math.min(100, dayNutrition.kcal / calorieGoal * 100)
    : 0;
  const exerciseTotal = shownRows.length;
  const activityTitle = selectedDay === today ? "Dnešní aktivita" : "Aktivita dne";
  let activityValue: string | number = "–";
  let activityUnit = "";
  let activityBadge = "";
  if (training.loaded && plan && beforePlan) {
    activityBadge = "Mimo plán";
  } else if (training.loaded && plan && exerciseTotal > 0) {
    activityValue = doneCount;
    activityUnit = `/ ${exerciseTotal} ${plural(exerciseTotal, "cvik", "cviky", "cviků")}`;
    activityBadge = doneCount === exerciseTotal ? "Hotovo" : doneCount > 0 ? `${Math.round(doneCount / exerciseTotal * 100)} %` : "Čeká";
  } else if (training.loaded && plan && dayMeals.length > 0) {
    activityValue = Math.round(dayNutrition.kcal).toLocaleString("cs-CZ");
    activityUnit = "kcal";
    activityBadge = `${dayMeals.length} ${plural(dayMeals.length, "jídlo", "jídla", "jídel")}`;
  } else if (training.loaded && plan) {
    activityValue = "Volno";
  }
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
    if (!authSession || !["dashboard", "meals"].includes(activePage)) {
      setNutritionTargets(null);
      setNutritionTargetError("");
      return;
    }

    let cancelled = false;
    setNutritionTargets(null);
    setNutritionTargetError("");
    getNutritionTargets(authSession.token)
      .then((targets) => {
        if (!cancelled) setNutritionTargets(targets);
      })
      .catch((cause: unknown) => {
        if (cancelled) return;
        if (cause instanceof ApiError && cause.status === 401) {
          signOut();
          return;
        }
        setNutritionTargetError(cause instanceof Error
          ? cause.message
          : "Denní nutriční cíl se nepodařilo načíst.");
      });
    return () => {
      cancelled = true;
    };
  }, [authSession, activePage]);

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
    training.reset();
    workoutHistory.reset();
    setSelectedWorkoutId(null);
    setPickTarget(null);
    setDialog(null);
  }

  function acceptSession(session: AuthSession) {
    try {
      localStorage.setItem(authStorageKey, JSON.stringify(session));
    } catch {
      setMealError("Přihlášení platí pouze do zavření této stránky; relaci nelze uložit.");
    }
    setAuthSession(session);
  }

  /** Ticks or unticks an exercise. In the workout detail the plan is read again: the first tick locks the workout, the last untick unlocks it. */
  async function toggleExercise(itemId: number, done: boolean) {
    await dayProgress.toggle(itemId, done);
    if (activePage === "workouts") void training.refresh();
  }

  function openWorkout(workout: Workout) {
    setActivePage("workouts");
    setWorkoutTab("plan");
    setSelectedWorkoutId(workout.id);
  }

  function toggleHowTo(item: PlanExercise) {
    if (openHowTo === item.id) {
      setOpenHowTo(null);
      return;
    }
    setOpenHowTo(item.id);
    const cached = howTo[item.exerciseId];
    if (!authSession || (cached !== undefined && cached !== howToFailed)) return;
    getExercise(authSession.token, item.exerciseId)
      .then((detail) => setHowTo((current) => ({ ...current, [item.exerciseId]: detail.description ?? "Popis cviku zatím není k dispozici." })))
      .catch((cause: unknown) => {
        if (cause instanceof ApiError && cause.status === 401) {
          signOut();
          return;
        }
        setHowTo((current) => ({ ...current, [item.exerciseId]: howToFailed }));
      });
  }

  function startPicking(workout: Workout) {
    setPickTarget({ dayId: workout.id, title: workout.title });
    setPickNotice("");
    setWorkoutTab("library");
    setSelectedWorkout(null);
    setSelectedExercise(null);
  }

  function finishPicking() {
    if (pickTarget) {
      setWorkoutTab("plan");
      setSelectedWorkoutId(pickTarget.dayId);
    }
    setPickTarget(null);
    setPickNotice("");
  }

  function closeDialog() {
    setDialog(null);
    training.dismiss();
  }

  function planDialog() {
    if (!dialog || !authSession) return null;
    const { busy, error } = training;
    switch (dialog.kind) {
      case "new-plan":
        return <NewPlanModal token={authSession.token} replacing={plan !== null} currentName={plan ? defaultPlanName(plan) : ""} busy={busy} error={error} onCancel={closeDialog}
          onSubmit={async (request) => {
            if (await training.create(request)) {
              setSelectedWorkoutId(null);
              setPlanNotice(request.previous === "SAVE" ? "Původní plán je uložený mezi uloženými plány." : "");
              setDialog(null);
            }
          }} />;
      case "save-plan":
        return <SavePlanModal defaultName={plan ? defaultPlanName(plan) : ""} busy={busy} error={error} onCancel={closeDialog}
          onSubmit={async (name) => {
            if (await training.save(name)) {
              setPlanNotice("Plán je uložený. Najdeš ho v „Vytvořit plán“ → „Z uložených“.");
              setDialog(null);
            }
          }} />;
      case "delete-plan":
        return <ConfirmModal title="Smazat plán" message="Plán zmizí z přehledu i se všemi tréninky a už ho nepůjde znovu vybrat. Co jsi odcvičil, zůstane v historii. Chceš si ho nechat na později, použij „Uložit na později“."
          confirmLabel="Smazat plán" busy={busy} error={error} onCancel={closeDialog}
          onConfirm={async () => {
            if (await training.remove()) {
              setSelectedWorkoutId(null);
              setDialog(null);
            }
          }} />;
      case "delete-record": {
        const { id, title, date } = dialog;
        return <ConfirmModal title="Smazat záznam" message={`Záznam tréninku „${title}“ z ${historyDate(date)} zmizí z historie. Plán se tím nezmění.`}
          confirmLabel="Smazat záznam" busy={workoutHistory.busy} error={workoutHistory.error} onCancel={closeDialog}
          onConfirm={async () => {
            if (await workoutHistory.remove(id)) {
              void training.refresh();
              setDialog(null);
            }
          }} />;
      }
      case "workout": {
        const editing = dialog.workout;
        const taken = workouts.filter((item) => item.id !== editing?.id).map((item) => item.weekday);
        return <WorkoutModal initial={editing ? { name: editing.title, weekday: editing.weekday, focus: editing.ownFocus } : null}
          days={week.map((item) => item.day)} takenDays={taken} defaultWeekday={editing?.weekday ?? firstFreeWeekday(taken)} busy={busy} error={error} onCancel={closeDialog}
          onSubmit={async (request) => {
            if (editing) {
              if (await training.updateWorkout(editing.id, request)) setDialog(null);
              return;
            }
            const id = await training.addWorkout(request);
            if (id !== null) {
              setWorkoutTab("plan");
              setPickTarget(null);
              setSelectedWorkoutId(id);
              setDialog(null);
            }
          }} />;
      }
      case "delete-workout": {
        const target = dialog.workout;
        return <ConfirmModal title="Smazat trénink" message={`Trénink „${target.title}“ zmizí z plánu. Data zůstanou uložená.`}
          confirmLabel="Smazat trénink" busy={busy} error={error} onCancel={closeDialog}
          onConfirm={async () => {
            if (await training.removeWorkout(target.id)) {
              setSelectedWorkoutId(null);
              setDialog(null);
            }
          }} />;
      }
      case "add-exercise": {
        const picked = dialog.exercise;
        return <ExerciseModal exerciseName={picked.name} item={null} busy={busy} error={error} onCancel={closeDialog}
          onSubmit={async (kind, prescription) => {
            if (pickTarget && await training.addExercise(pickTarget.dayId, { exerciseId: picked.id, kind, prescription })) {
              setPickNotice(`Přidáno: ${picked.name}.`);
              setDialog(null);
            }
          }} />;
      }
      case "edit-exercise": {
        const { workout, exercise } = dialog;
        return <ExerciseModal exerciseName={exercise.item.name} item={exercise.item} busy={busy} error={error} onCancel={closeDialog}
          onSubmit={async (_kind, prescription) => {
            if (await training.updateExercise(workout.id, exercise.item.id, prescription)) setDialog(null);
          }} />;
      }
      case "untick": {
        const target = dialog.item;
        return <ConfirmModal title="Odebrat odškrtnutí" message={`Cvik „${target.name}“ bude znovu neodškrtnutý.${record?.exercises.find((entry) => entry.exercise.id === target.id)?.sets.length ? " Zapsané série se smažou." : ""}${progressDate === today ? " Když odebereš odškrtnutí všech cviků, trénink se odemkne pro úpravy." : ""}`}
          confirmLabel="Odebrat odškrtnutí" busy={false} error="" onCancel={closeDialog}
          onConfirm={() => {
            void toggleExercise(target.id, false);
            setDialog(null);
          }} />;
      }
      case "sets": {
        const { item, date, current, effort } = dialog;
        return <SetsModal token={authSession.token} exerciseId={item.exerciseId} date={date} exerciseName={item.name}
          prescription={formatPrescription(item)} plannedSets={item.sets} plannedReps={item.repsMin ?? 10}
          plannedRepsMax={item.repsMax ?? item.repsMin ?? 10} current={current} currentEffort={effort}
          error={dayProgress.error} onCancel={closeDialog}
          onSubmit={async (sets, rating) => {
            if (await dayProgress.logSets(item.id, sets, rating)) {
              if (activePage === "workouts") void training.refresh();
              setDialog(null);
            }
          }} />;
      }
      case "unlock": {
        const { title } = dialog;
        return <ConfirmModal title="Odemknout trénink" message={`Odebereš odškrtnutí všech cviků tréninku „${title}“ a půjde zase upravovat.`}
          confirmLabel="Odemknout trénink" busy={false} error={dayProgress.error} onCancel={closeDialog}
          onConfirm={async () => {
            if (await dayProgress.clear()) {
              void training.refresh();
              setDialog(null);
            }
          }} />;
      }
    }
  }
  async function sendAiCommand() {
    const trimmed = aiText.trim();
    if (!trimmed || !authSession || aiLoading || aiOff) return;

    const history = aiConversation(aiMessages);
    setAiText("");
    setAiMessages((prev) => [...prev, { role: "user", text: trimmed }]);
    setAiLoading(true);

    try {
      const res = await sendAiMessage(authSession.token, {
        message: trimmed,
        selectedDate: selectedDay,
        history,
      });
      setAiMessages((prev) => {
        if (res.proposal.length === 0) return [...prev, { role: "assistant", text: res.reply }];
        // Only one proposal is open at a time: a new one replaces the one still waiting.
        const open = prev.map((message): AiMessage => message.proposalState === "pending" ? { ...message, proposalState: "superseded" } : message);
        return [...open, { role: "assistant", text: res.reply, proposal: res.proposal, proposalState: "pending" }];
      });
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) {
        signOut();
        return;
      }
      const msg = cause instanceof Error ? cause.message : "Asistent teď neodpovídá.";
      setAiMessages((prev) => [...prev, { role: "assistant", text: msg, error: true }]);
    } finally {
      setAiLoading(false);
    }
  }

  function updateAiMessage(index: number, change: Partial<AiMessage>) {
    setAiMessages((prev) => prev.map((message, position) => position === index ? { ...message, ...change } : message));
  }

  /** The changes of a proposal are made all together by the server, or none of them. */
  async function confirmAiProposal(index: number) {
    const message = aiMessages[index];
    if (!authSession || !message?.proposal || message.proposalState !== "pending") return;

    updateAiMessage(index, { proposalState: "applying" });
    try {
      const result = await applyAiProposal(authSession.token, message.proposal.map((item) => item.action));
      updateAiMessage(index, { proposalState: "applied", proposalError: undefined });
      const summaries = message.proposal.map((item) => item.summary);
      setAiHistory((prev) => [...summaries, ...prev].slice(0, 6));
      if (result.planUpdated) {
        void training.refresh();
      }
      if (result.mealsUpdated) {
        getMeals(authSession.token, selectedDay).then(setMealEntries).catch(() => {});
      }
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) {
        signOut();
        return;
      }
      updateAiMessage(index, {
        proposalState: "failed",
        proposalError: cause instanceof Error ? cause.message : "Asistent teď neodpovídá.",
      });
    }
  }

  function aiProposalCard(message: AiMessage, index: number) {
    if (!message.proposal || !message.proposalState) return null;
    return (
      <AiProposalCard
        proposal={message.proposal}
        state={message.proposalState}
        error={message.proposalError}
        onConfirm={() => void confirmAiProposal(index)}
        onReject={() => updateAiMessage(index, { proposalState: "rejected" })}
      />
    );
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
    // Clip, not hidden: hidden makes the shell a scroll container, and sticky elements inside it never stick.
    <div className={`app-shell overflow-x-clip [&_button:focus-visible]:outline-2 [&_button:focus-visible]:outline-violet-500 [&_input:focus-visible]:outline-2 [&_input:focus-visible]:outline-violet-500 [&_select:focus-visible]:outline-2 [&_select:focus-visible]:outline-violet-500 ${theme === "dark" ? darkThemeClasses : ""}`}>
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
            <p className="eyebrow">{activePage === "dashboard" ? overviewDateLabel(new Date(`${selectedDay}T12:00:00`)) : pageCopy[activePage].eyebrow}</p>
            <h1>{pageCopy[activePage].title}</h1>
            <p className="subtitle">{activePage === "workouts" && plan
              ? planSummary(plan)
              : activePage === "dashboard"
                ? dashboardSubtitle
                : activePage === "meals" && nutritionTargets
                  ? `Denní cíl ${nutritionTargets.kcal.toLocaleString("cs-CZ")} kcal podle tvého profilu.`
                  : pageCopy[activePage].subtitle}</p>
          </div>
          <div className="top-actions">
            <Button className="search-button"><Icon name="search" size={18} /><span>Hledat</span><kbd>⌘ K</kbd></Button>
            <Button className="icon-button" onClick={() => setAssistantOpen(true)}><Icon name="sparkles" /></Button>
          </div>
        </header>

        {activePage === "dashboard" && <>
        <section className="week-strip" aria-label="Výběr dne">
          <Button className="week-arrow" title="Předchozí týden" onClick={() => shiftWeek(-1)}><Icon name="arrow" size={17} /></Button>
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
          <Button className="week-arrow next" title="Další týden" onClick={() => shiftWeek(1)}><Icon name="arrow" size={17} /></Button>
        </section>

        <section className="metrics-grid">
          <article className="metric-card">
            <span className="metric-icon purple"><Icon name="dumbbell" /></span>
            <div><p>Tréninky tento týden</p><strong>{weekPlanned ? weekCompleted : "–"} <small>/ {weekPlanned}</small></strong></div>
            <div className="mini-bars">{Array.from({ length: weekPlanned }, (_, index) => <i className={index < weekCompleted ? "done" : ""} key={index} />)}</div>
          </article>
          <article className="metric-card">
            <span className="metric-icon orange"><Icon name="activity" /></span>
            <div><p>{activityTitle}</p><strong>{activityValue}{activityUnit ? <> <small>{activityUnit}</small></> : null}</strong></div>
            {activityBadge ? <span className="trend">{activityBadge}</span> : null}
          </article>
          <article className="metric-card">
            <span className="metric-icon green"><Icon name="chart" /></span>
            <div><p>Aktuální hmotnost</p><strong>82,4 <small>kg</small></strong></div>
            <span className="delta">−0,6 kg</span>
          </article>
        </section>

        <section className="content-grid">
          <article className="panel workout-panel">
            {!plan && !record ? (
              <div className="empty-workout">
                <span className="metric-icon purple"><Icon name="dumbbell" /></span>
                <h3>{training.loaded ? "Zatím nemáš žádný plán" : "Načítám plán…"}</h3>
                {training.loaded && (
                  <>
                    <p>Vygeneruj plán podle svého nastavení, nebo si sestav vlastní.</p>
                    <Button className="accent-button" onClick={() => setDialog({ kind: "new-plan" })}><Icon name="plus" size={16} /> Vytvořit plán</Button>
                  </>
                )}
              </div>
            ) : beforePlan ? (
              <>
                <div className="panel-heading">
                  <div><span className="section-label">TRÉNINK · {dateLabel}</span><h2>Plán ještě nezačal</h2></div>
                </div>
                <p className="workout-note">Tréninky z tohoto plánu platí až ode dne, kdy jsi ho vytvořil.</p>
              </>
            ) : dashboardRecord || dashboardWorkout ? (
              <>
                <div className="panel-heading">
                  <div><span className="section-label">{selectedDay === today ? "DNEŠNÍ TRÉNINK" : "TRÉNINK"} · {dateLabel}</span><h2>{shownTitle}</h2></div>
                  {dashboardWorkout && <Button className="ghost-button" onClick={() => openWorkout(dashboardWorkout)}>Detail plánu <Icon name="arrow" size={16} /></Button>}
                </div>
                <div className="workout-meta">
                  <span><Icon name="clock" size={17} /> {shownMinutes} min</span>
                  <span><Icon name="dumbbell" size={17} /> {shownSets} {plural(shownSets, "série", "série", "sérií")}</span>
                  <span><Icon name="activity" size={17} /> {doneCount} z {shownRows.length} hotovo</span>
                </div>
                {selectedDay > today && <p className="workout-note">Cviky půjde odškrtávat až v den tréninku.</p>}
                {selectedDay === today && doneCount > 0 && <p className="workout-note">{lockedWorkoutNote}</p>}
                {dayProgress.error && <p className="plan-error" role="alert">{dayProgress.error}</p>}
                {shownRows.length ? (
                  <div className="exercise-list">
                    {shownRows.map((exercise, index) => {
                      const done = doneIds.has(exercise.item.id);
                      return (
                        <div className={`exercise-row ${done ? "done" : ""}`} key={exercise.item.id}>
                          <button aria-label={`${done ? "Zrušit odškrtnutí" : "Odškrtnout"}: ${exercise.item.name}`} aria-pressed={done} className="check-button" disabled={selectedDay > today || !progress} onClick={() => { if (done) setDialog({ kind: "untick", item: exercise.item }); else void toggleExercise(exercise.item.id, true); }} type="button">
                            {done && <Icon name="check" size={16} />}
                          </button>
                          <span className="exercise-number">{String(index + 1).padStart(2, "0")}</span>
                          <div className="exercise-name">
                            <strong>{exercise.item.name}</strong><small>{exercise.prescription}</small>
                            <LoggedSetsInfo bests={exercise.bests} next={exercise.next} sets={exercise.sets} />
                            {!done && exercise.target && <TimedTargetInfo target={exercise.target} />}
                            {done && exercise.nextSeconds != null && <TimedRating disabled={!progress} effort={exercise.effort} nextSeconds={exercise.nextSeconds} onRate={(effort) => void dayProgress.rate(exercise.item.id, effort)} seconds={exercise.item.durationSeconds ?? 0} sets={exercise.item.sets} />}
                          </div>
                          {isRepBased(exercise.item) && <button className="row-action" disabled={selectedDay > today || !progress} onClick={() => setDialog({ kind: "sets", item: exercise.item, date: progressDate, current: exercise.sets, effort: exercise.effort })} type="button">{exercise.sets.length ? "Upravit série" : "Zapsat série"}</button>}
                          <strong className="exercise-weight">{exercise.rest ? `Pauza ${exercise.rest}` : ""}</strong>
                          {dashboardWorkout && <Button className="row-arrow" onClick={() => openWorkout(dashboardWorkout)}><Icon name="arrow" size={17} /></Button>}
                        </div>
                      );
                    })}
                  </div>
                ) : (
                  <p className="workout-note">Trénink zatím nemá cviky, přidáš je v jeho detailu.</p>
                )}
                {dashboardWorkout && (
                  <Button className="primary-button" onClick={() => openWorkout(dashboardWorkout)}>
                    <Icon name="dumbbell" size={18} /> Otevřít trénink
                  </Button>
                )}
              </>
            ) : (
              <>
                <div className="panel-heading">
                  <div><span className="section-label">{selectedDay === today ? "DNES" : "TRÉNINK"} · {dateLabel}</span><h2>Volný den</h2></div>
                </div>
                <p className="workout-note">{nextWorkout ? `Další trénink: ${nextWorkout.day} – ${nextWorkout.title}.` : "V plánu zatím nemáš žádný trénink."}</p>
                <Button className="primary-button" onClick={() => setActivePage("workouts")}>
                  <Icon name="dumbbell" size={18} /> Zobrazit plán
                </Button>
              </>
            )}
          </article>

          <div className="right-column">
            <article className="panel nutrition-panel">
              <div className="panel-heading compact">
                <div><span className="section-label">VÝŽIVA</span><h2>Dnešní přehled</h2></div>
                <Button className="more-button">•••</Button>
              </div>
              <div className="calorie-summary">
                <div className="calorie-ring" style={{ background: `conic-gradient(#8c5cf6 0 ${calorieProgress}%, #ede8f5 ${calorieProgress}% 100%)` }}>
                  <span><strong>{Math.round(dayNutrition.kcal).toLocaleString("cs-CZ")}</strong><small>{calorieGoal ? `z ${calorieGoal.toLocaleString("cs-CZ")} kcal` : "cíl nedostupný"}</small></span>
                </div>
                <div className="macro-list">
                  <div><span><i className="protein" />Bílkoviny</span><strong>{Math.round(dayNutrition.protein)} <small>/ {nutritionTargets?.proteinG ?? "—"} g</small></strong></div>
                  <div><span><i className="carbs" />Sacharidy</span><strong>{Math.round(dayNutrition.carbs)} <small>/ {nutritionTargets?.carbsG ?? "—"} g</small></strong></div>
                  <div><span><i className="fats" />Tuky</span><strong>{Math.round(dayNutrition.fat)} <small>/ {nutritionTargets?.fatG ?? "—"} g</small></strong></div>
                </div>
              </div>
              {nutritionTargetError && <p className="no-food-results" role="status">{nutritionTargetError}</p>}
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
                <Button className={workoutTab === "plan" ? "selected" : ""} onClick={() => { setWorkoutTab("plan"); setSelectedWorkout(null); setPickTarget(null); }}>Týdenní plán</Button>
                <Button className={workoutTab === "history" ? "selected" : ""} onClick={() => { setWorkoutTab("history"); setSelectedWorkout(null); setPickTarget(null); }}>Historie</Button>
                <Button className={workoutTab === "library" ? "selected" : ""} onClick={() => { setWorkoutTab("library"); setSelectedWorkout(null); setSelectedExercise(null); }}>Knihovna cviků</Button>
              </div>
              {workoutTab === "plan" && !selectedWorkout && plan && (
                <div className="plan-actions">
                  <Button className="outline-small" onClick={() => setDialog({ kind: "save-plan" })}>Uložit na později</Button>
                  <Button className="outline-small" onClick={() => setDialog({ kind: "new-plan" })}>Nový plán</Button>
                  <Button className="outline-small danger" onClick={() => setDialog({ kind: "delete-plan" })}>Smazat plán</Button>
                  <Button className="accent-button" disabled={freeWeekdays === 0} title={freeWeekdays === 0 ? "Každý den už má trénink." : undefined} onClick={() => setDialog({ kind: "workout", workout: null })}><Icon name="plus" size={17} /> Nový trénink</Button>
                </div>
              )}
            </div>

            {pickTarget && workoutTab === "library" && !selectedWorkout && (
              <div className="pick-banner">
                <span>Přidáváš cviky do tréninku „{pickTarget.title}“. {pickNotice}</span>
                <Button className="accent-button" onClick={finishPicking}>Hotovo</Button>
              </div>
            )}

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
                  <div className="detail-stats"><span><Icon name="clock" size={16} />{selectedWorkout.meta.split(" · ")[1]}</span><span><Icon name="dumbbell" size={16} />{selectedWorkout.exercises.length} {plural(selectedWorkout.exercises.length, "cvik", "cviky", "cviků")}</span></div>
                </article>
                <article className="panel workout-exercises-panel">
                  <div className="panel-heading">
                    <div><span className="section-label">PRŮBĚH TRÉNINKU</span><h2>Seznam cviků</h2></div>
                    {!selectedWorkout.locked && (
                      <div className="workout-actions">
                        <Button className="accent-button" onClick={() => startPicking(selectedWorkout)}><Icon name="plus" size={16} /> Přidat cvik</Button>
                        <Button className="outline-small" onClick={() => setDialog({ kind: "workout", workout: selectedWorkout })}>Upravit</Button>
                        <Button className="outline-small danger" onClick={() => setDialog({ kind: "delete-workout", workout: selectedWorkout })}>Smazat trénink</Button>
                      </div>
                    )}
                  </div>
                  {selectedWorkout.locked && (
                    <div className="pick-banner">
                      <span><Icon name="lock" size={14} /> {lockedWorkoutNote}</span>
                      <Button className="outline-small" onClick={() => setDialog({ kind: "unlock", title: selectedWorkout.title })}>Odemknout trénink</Button>
                    </div>
                  )}
                  {training.error && <p className="plan-error" role="alert">{training.error}</p>}
                  {selectedWorkout.exercises.length ? (
                    <div className="detail-exercise-list">
                      {selectedWorkout.exercises.map((exercise, index) => {
                        const item = exercise.item;
                        const done = doneIds.has(item.id);
                        const tickable = !detailFuture && progress !== null && (!record || (record.planDayId === selectedWorkout.id && record.exercises.some((logged) => logged.exercise.id === item.id)));
                        const logged = tickable && record ? record.exercises.find((entry) => entry.exercise.id === item.id) : undefined;
                        const target = timedTarget(item.id, logged?.exercise.durationSeconds);
                        const prescription = item.role !== "TIMED" ? exercise.prescription
                          : logged ? formatPrescription(logged.exercise)
                            : target ? formatPrescription({ ...item, durationSeconds: target.seconds }) : exercise.prescription;
                        return (
                          <div className={`detail-exercise with-check ${done ? "done" : ""}`} key={item.id}>
                            <button aria-label={`${done ? "Odebrat odškrtnutí" : "Odškrtnout"}: ${item.name}`} aria-pressed={done} className="check-button" disabled={!tickable} onClick={() => { if (done) setDialog({ kind: "untick", item }); else void toggleExercise(item.id, true); }} title={detailFuture ? "Cviky půjde odškrtávat až v den tréninku." : undefined} type="button">
                              {done && <Icon name="check" size={16} />}
                            </button>
                            <span className="detail-exercise-number">{String(index + 1).padStart(2, "0")}</span>
                            <div className="detail-exercise-main">
                              <strong>{item.name}</strong>
                              <span>{prescription}</span>
                              {item.muscles.length > 0 && <p>{item.muscles.join(" · ")}</p>}
                              {logged && <LoggedSetsInfo bests={logged.bests} next={logged.next} sets={logged.sets} />}
                              {!done && target && <TimedTargetInfo target={target} />}
                              {done && logged?.nextSeconds != null && <TimedRating disabled={!tickable} effort={logged.effort} nextSeconds={logged.nextSeconds} onRate={(effort) => void dayProgress.rate(item.id, effort)} seconds={logged.exercise.durationSeconds ?? 0} sets={logged.exercise.sets} />}
                              <div className="exercise-actions">
                                <button className="row-action" onClick={() => toggleHowTo(item)} type="button">{openHowTo === item.id ? "Skrýt postup" : "Jak cvik provést"}</button>
                                {isRepBased(item) && <button className="row-action" disabled={!tickable} onClick={() => setDialog({ kind: "sets", item, date: progressDate, current: logged?.sets ?? [], effort: logged?.effort ?? null })} type="button">{logged?.sets.length ? "Upravit série" : "Zapsat série"}</button>}
                                {!selectedWorkout.locked && (
                                  <>
                                    <button aria-label="Posunout výš" className="row-action" disabled={training.busy || index === 0} onClick={() => void training.moveExercise(selectedWorkout.id, item.id, "UP")} type="button">↑</button>
                                    <button aria-label="Posunout níž" className="row-action" disabled={training.busy || index === selectedWorkout.exercises.length - 1} onClick={() => void training.moveExercise(selectedWorkout.id, item.id, "DOWN")} type="button">↓</button>
                                    <button className="row-action" onClick={() => setDialog({ kind: "edit-exercise", workout: selectedWorkout, exercise })} type="button">Upravit</button>
                                    <button className="row-action danger" disabled={training.busy} onClick={() => void training.removeExercise(selectedWorkout.id, item.id)} type="button">Odebrat</button>
                                  </>
                                )}
                              </div>
                              {openHowTo === item.id && <p className="howto-text">{howTo[item.exerciseId] ?? "Načítám popis…"}</p>}
                            </div>
                            {exercise.rest && <span className="rest-pill"><Icon name="clock" size={14} /> Pauza {exercise.rest}</span>}
                          </div>
                        );
                      })}
                    </div>
                  ) : (
                    <div className="empty-workout"><span className="metric-icon purple"><Icon name="dumbbell" /></span><h3>Trénink zatím nemá cviky</h3><p>Vyber cviky z knihovny a sestav si vlastní trénink.</p><Button className="outline-small" onClick={() => startPicking(selectedWorkout)}>Vybrat cviky z knihovny</Button></div>
                  )}
                </article>
              </div>
            ) : workoutTab === "plan" ? (
              <>
                {planNotice && <div className="pick-banner"><span>{planNotice}</span><Button className="outline-small" onClick={() => setPlanNotice("")}>Zavřít</Button></div>}
                {training.error && <p className="plan-error" role="alert">{training.error}</p>}
                {plan ? (
                  workouts.length > 0 ? (
                    <div className="workout-days-grid">
                      {workouts.map((workout) => (
                        <article className={`workout-day-card ${workout.tone}`} key={workout.id}>
                          <div className="workout-card-top"><span className="day-tile">{workout.day}</span><span className="state-pill">{workout.locked && <Icon name="lock" size={10} />}{workout.state}</span></div>
                          <h3>{workout.title}</h3><p>{workout.meta}</p>
                          <div className="muscle-visual"><Icon name="dumbbell" size={32} /></div>
                          <Button className="card-link" onClick={() => setSelectedWorkout(workout)}>{workout.tone === "today" ? "Otevřít trénink" : "Zobrazit detail"} <Icon name="arrow" size={15} /></Button>
                        </article>
                      ))}
                    </div>
                  ) : (
                    <div className="panel plan-empty">
                      <div className="empty-workout">
                        <span className="metric-icon purple"><Icon name="dumbbell" /></span>
                        <h3>Plán zatím nemá žádné tréninky</h3>
                        <p>Přidej první trénink a doplň do něj cviky z knihovny.</p>
                        <Button className="accent-button" onClick={() => setDialog({ kind: "workout", workout: null })}><Icon name="plus" size={16} /> Nový trénink</Button>
                      </div>
                    </div>
                  )
                ) : training.loaded && (
                  <div className="panel plan-empty">
                    <div className="empty-workout">
                      <span className="metric-icon purple"><Icon name="dumbbell" /></span>
                      <h3>Zatím nemáš žádný plán</h3>
                      <p>Vygeneruj plán podle svého nastavení, nebo si sestav vlastní.</p>
                      <Button className="accent-button" onClick={() => setDialog({ kind: "new-plan" })}><Icon name="plus" size={16} /> Vytvořit plán</Button>
                    </div>
                  </div>
                )}
                {plan && (
                <div className="panel exercise-library">
                  <div className="panel-heading">
                    <div><span className="section-label">RYCHLÝ PŘEHLED</span><h2>Poslední tréninky</h2></div>
                    <Button className="ghost-button" onClick={() => setWorkoutTab("history")}>Celá historie <Icon name="arrow" size={16} /></Button>
                  </div>
                  {workoutHistory.items.length ? (
                    <HistoryTable entries={workoutHistory.items.slice(0, 3)} onOpen={(id) => { setWorkoutTab("history"); void workoutHistory.openRecord(id); }} />
                  ) : (
                    <p className="workout-note">{workoutHistory.loaded ? "Zatím tu nic není. Trénink se tu objeví po prvním odškrtnutém cviku." : "Načítám…"}</p>
                  )}
                </div>
                )}
              </>
            ) : workoutTab === "history" ? (
              historyRecord ? (
                <div className="workout-detail">
                  <Button className="back-button" onClick={workoutHistory.closeRecord}><Icon name="arrow" size={16} /> Zpět na historii</Button>
                  <article className="panel workout-detail-hero">
                    <div className="detail-day">{weekdayShort(historyRecord.date)}</div>
                    <div>
                      <span className="section-label">{historyDate(historyRecord.date).toLocaleUpperCase("cs")}</span>
                      <h2>{historyRecord.title}</h2>
                      <p>{[...new Set(historyRecord.exercises.flatMap(({ exercise }) => exercise.muscles))].slice(0, 4).join(" · ")}</p>
                    </div>
                    <div className="detail-stats">
                      <span><Icon name="dumbbell" size={16} />{recordDone} z {historyRecord.exercises.length} {historyRecord.exercises.length === 1 ? "cviku" : "cviků"}</span>
                      <span><Icon name="activity" size={16} />{recordSets} {plural(recordSets, "série", "série", "sérií")}</span>
                      {historyRecord.volumeKg > 0 && <span><Icon name="chart" size={16} />{volumeLabel(historyRecord.volumeKg)} objem</span>}
                    </div>
                  </article>
                  <article className="panel workout-exercises-panel">
                    <div className="panel-heading">
                      <div><span className="section-label">ZAZNAMENANÝ TRÉNINK</span><h2>Seznam cviků</h2></div>
                      <div className="workout-actions">
                        <Button className="outline-small danger" onClick={() => setDialog({ kind: "delete-record", id: historyRecord.id, title: historyRecord.title, date: historyRecord.date })}>Smazat záznam</Button>
                      </div>
                    </div>
                    <p className="workout-note">Tak, jak byl trénink naplánovaný v ten den. Pozdější změny plánu se ho netýkají.</p>
                    {workoutHistory.error && <p className="plan-error" role="alert">{workoutHistory.error}</p>}
                    <div className="detail-exercise-list">
                      {historyRecord.exercises.map(({ exercise, done, sets, bests }, index) => (
                        <div className={`detail-exercise with-check ${done ? "done" : ""}`} key={exercise.id}>
                          <span aria-label={done ? "Hotovo" : "Nehotovo"} className="check-button" role="img">{done && <Icon name="check" size={16} />}</span>
                          <span className="detail-exercise-number">{String(index + 1).padStart(2, "0")}</span>
                          <div className="detail-exercise-main">
                            <strong>{exercise.name}</strong>
                            <span>{formatPrescription(exercise)}</span>
                            {exercise.muscles.length > 0 && <p>{exercise.muscles.join(" · ")}</p>}
                            <LoggedSetsInfo bests={bests} sets={sets} />
                          </div>
                          {exercise.role !== "CARDIO" && <span className="rest-pill"><Icon name="clock" size={14} /> Pauza {exercise.restSeconds} s</span>}
                        </div>
                      ))}
                    </div>
                  </article>
                </div>
              ) : (
                <article className="panel history-page">
                  <div className="panel-heading"><div><span className="section-label">TVŮJ PROGRES</span><h2>Historie tréninků</h2></div><span className="history-summary">{workoutHistory.total > 0 ? `${workoutHistory.total} ${plural(workoutHistory.total, "trénink", "tréninky", "tréninků")} celkem` : ""}</span></div>
                  {workoutHistory.error && <p className="plan-error" role="alert">{workoutHistory.error}</p>}
                  {workoutHistory.loadingRecord && <p className="workout-note" role="status">Načítám trénink…</p>}
                  {workoutHistory.loaded && workoutHistory.items.length === 0 ? (
                    <div className="empty-workout"><span className="metric-icon purple"><Icon name="activity" /></span><h3>Zatím tu nic není</h3><p>Trénink se v historii objeví, jakmile odškrtneš první cvik.</p></div>
                  ) : (
                    <HistoryTable entries={workoutHistory.items} onOpen={(id) => void workoutHistory.openRecord(id)} />
                  )}
                  {workoutHistory.hasMore && <div className="history-more"><Button className="outline-small" disabled={workoutHistory.busy} onClick={() => void workoutHistory.loadMore()}>Zobrazit starší</Button></div>}
                </article>
              )
            ) : selectedExercise ? (
              <div className="workout-detail">
                <Button className="back-button" onClick={() => setSelectedExercise(null)}><Icon name="arrow" size={16} /> Zpět do knihovny</Button>
                <article className="panel exercise-detail">
                  <span className="section-label">{(selectedExercise.category?.name ?? "Cvik").toLocaleUpperCase("cs")}</span>
                  <h2>{selectedExercise.name}</h2>
                  {pickTarget && <Button className="accent-button pick-add" onClick={() => setDialog({ kind: "add-exercise", exercise: selectedExercise })}><Icon name="plus" size={16} /> Přidat do tréninku</Button>}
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
                            <div className="library-card-actions">
                              <Button className="card-link" onClick={() => openExercise(exercise)}>Zobrazit detail <Icon name="arrow" size={15} /></Button>
                              {pickTarget && <Button className="outline-small pick-add" onClick={() => setDialog({ kind: "add-exercise", exercise })}><Icon name="plus" size={14} /> Přidat do tréninku</Button>}
                            </div>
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
                    <MealPlanPanel
                      date={selectedDay}
                      onApplied={(entries) => {
                        setMealEntries((current) => [...current, ...entries].sort((a, b) => a.time.localeCompare(b.time)));
                        setSelectedMeal(null);
                        setMealError("");
                      }}
                      onUnauthorized={signOut}
                      token={authSession.token}
                    />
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
                  <span className="section-label">DENNÍ CÍL</span><h2>{calorieGoal ? `${calorieGoal.toLocaleString("cs-CZ")} kcal` : "Nedostupný"}</h2>
                  <div className="goal-progress"><i style={{ width: `${calorieProgress}%` }} /></div>
                  <div className="goal-numbers"><span><strong>{Math.round(dayNutrition.kcal)}</strong> naplánováno</span><span><strong>{calorieGoal ? Math.max(0, Math.round(calorieGoal - dayNutrition.kcal)) : "—"}</strong> zbývá</span></div>
                  {[
                    ["Bílkoviny", dayNutrition.protein, nutritionTargets?.proteinG ?? null, "protein"],
                    ["Sacharidy", dayNutrition.carbs, nutritionTargets?.carbsG ?? null, "carbs"],
                    ["Tuky", dayNutrition.fat, nutritionTargets?.fatG ?? null, "fats"],
                  ].map((macro) => <div className="macro-progress" key={macro[0]}><span>{macro[0]}<strong>{Number(macro[1]).toFixed(1)} / {macro[2] ?? "—"} g</strong></span><div><i className={String(macro[3])} style={{ width: `${macro[2] ? Math.min(100, Number(macro[1]) / Number(macro[2]) * 100) : 0}%` }} /></div></div>)}
                  {nutritionTargetError && <p className="no-food-results" role="status">{nutritionTargetError}</p>}
                </article>
                <article className="panel food-search-card">
                  <span className="metric-icon orange"><Icon name="search" /></span>
                  <h3>Databáze potravin</h3>
                  <p>Vyhledej potravinu a přidej ji do jídelníčku včetně nutričních hodnot.</p>
                  <Button className="outline-button" onClick={openFoodSearch}><Icon name="search" size={16} /> Vyhledat potravinu</Button>
                  <small>Lokální česká databáze + Open Food Facts</small>
                </article>
              </aside>
            </div>
          </section>
        )}

        {activePage === "stats" && authSession && <Statistics token={authSession.token} onUnauthorized={signOut} />}

        {activePage === "ai" && (
          <section className="page-content ai-page">
            <div className="ai-workspace">
              <div className="ai-conversation panel">
                <div className="conversation-title"><span className="ai-symbol"><Icon name="sparkles" size={21} /></span><div><strong>FitPlanner AI</strong><small role="status"><i className={aiStatus === "ready" || aiStatus === "checking" ? undefined : "off"} /> {aiStatusText[aiStatus]}</small></div><Button className="more-button">•••</Button></div>
                  <div className="conversation-body">
                    <div className="assistant-chat-row"><span className="bot-avatar"><Icon name="bot" size={18} /></span><div className="chat-bubble">Ahoj, s čím ti dnes můžu pomoct? Můžu navrhnout úpravu tréninkového plánu nebo jídelníčku, ty pak potvrdíš, a poradit s progressem.</div></div>
                    {aiMessages.map((msg, idx) =>
                      msg.role === "user" ? (
                        <div className="user-chat-row" key={idx}><div className="chat-bubble">{msg.text}</div><span className="avatar">TY</span></div>
                      ) : (
                        <div className="assistant-chat-row" key={idx}><span className="bot-avatar"><Icon name="bot" size={18} /></span><div className="chat-column"><div className="chat-bubble">{msg.text}</div>{aiProposalCard(msg, idx)}</div></div>
                      )
                    )}
                    {aiLoading && <div className="assistant-chat-row"><span className="bot-avatar"><Icon name="bot" size={18} /></span><div className="chat-bubble">Přemýšlím…</div></div>}
                    <div ref={aiEndRef} />
                  </div>
                <form className="ai-compose" onSubmit={(event) => { event.preventDefault(); sendAiCommand(); }}>
                  <input aria-label="Zpráva pro AI asistenta" disabled={aiOff} value={aiText} onChange={(event) => setAiText(event.target.value)} placeholder={aiOff ? "Asistent není nastavený." : "Napiš například: Tento týden můžu cvičit jen 3 dny…"} />
                  <Button className="send-button" type="submit" disabled={aiOff}><Icon name="arrow" size={18} /></Button>
                </form>
                <small className="ai-disclaimer">AI může dělat chyby. Změny plánu a jídelníčku se provedou až po tvém potvrzení.</small>
              </div>
              <aside className="ai-tools">
                <article className="panel">
                  <span className="section-label">RYCHLÉ AKCE</span>
                  <div className="quick-actions">
                    {[
                      ["dumbbell", "Upravit trénink", "Změnit dny nebo cviky", "Tento týden můžu cvičit jen pondělí, středu a pátek."],
                      ["food", "Upravit jídelníček", "Nahradit jídlo nebo surovinu", "Nemám kuřecí maso, nahraď ho v dnešním obědě."],
                      ["chart", "Analyzovat progres", "Shrnutí výkonů a trendů", "Jak se změnil můj bench press za poslední měsíc?"],
                    ].map((action) => <Button className="quick-action" key={action[1]} disabled={aiOff} onClick={() => setAiText(action[3])}><span className="metric-icon purple"><Icon name={action[0] as IconName} /></span><span><strong>{action[1]}</strong><small>{action[2]}</small></span><Icon name="arrow" size={16} /></Button>)}
                  </div>
                </article>
                <article className="panel recent-changes">
                  <span className="section-label">POSLEDNÍ ZMĚNY</span>
                  <h3>Historie asistenta</h3>
                  {aiHistory.length === 0 ? (
                    <p className="text-sm text-slate-600">Zatím nebyly provedeny žádné úpravy.</p>
                  ) : (
                    aiHistory.map((item, idx) => (
                      <div key={idx}><i className="success-icon"><Icon name="check" size={13} /></i><span><strong>{item}</strong><small>Právě teď</small></span></div>
                    ))
                  )}
                </article>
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
                  ["account", "lock", "Účet a heslo"],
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
                {settingsTab === "profile" && authSession && <PersonalSettings token={authSession.token} onUnauthorized={signOut} />}

                {settingsTab === "account" && authSession && <AccountSettings token={authSession.token} onSessionChanged={acceptSession} onSignedOut={signOut} />}

                {settingsTab === "goals" && authSession && <GoalsSettings token={authSession.token} onUnauthorized={signOut} />}

                {settingsTab === "nutrition" && (
                  authSession && <DietSettings token={authSession.token} onUnauthorized={signOut} />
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

      {planDialog()}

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
                  <span><strong>{food.code.startsWith("catalog:") ? "MÍSTNÍ" : "OFF"}</strong><small>{food.code.startsWith("catalog:") ? "databáze" : "produkt"}</small></span>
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
              <div><strong>FitPlanner AI</strong><small role="status">{aiDrawerStatusText[aiStatus]}</small></div>
              <Button className="close-button" onClick={() => setAssistantOpen(false)}>×</Button>
            </div>
            <div className="assistant-body">
              <div className="ai-message">Ahoj, co dnes potřebuješ upravit? Navrhnu změnu tréninku nebo jídelníčku a provedu ji, až ji potvrdíš.</div>
              {aiMessages.map((msg, idx) => (
                <Fragment key={idx}>
                  <div className={`ai-message ${msg.role === "user" ? "reply" : ""}`}>{msg.text}</div>
                  {aiProposalCard(msg, idx)}
                </Fragment>
              ))}
              {aiLoading && <div className="ai-message">Přemýšlím…</div>}
              <div ref={aiDrawerEndRef} />
              <div className="suggestions">
                <Button disabled={aiOff} onClick={() => setAiText("Přesuň pondělní trénink na pátek")}>Přesunout trénink</Button>
                <Button disabled={aiOff} onClick={() => setAiText("Přidej k dnešnímu obědu 150 g lososa")}>Přidat jídlo</Button>
              </div>
            </div>
            <form className="assistant-input" onSubmit={(event) => { event.preventDefault(); sendAiCommand(); }}>
              <input aria-label="Zpráva pro AI asistenta" disabled={aiOff} onChange={(event) => setAiText(event.target.value)} placeholder={aiOff ? "Asistent není nastavený." : "Napiš, co chceš změnit…"} value={aiText} />
              <Button className="send-button" disabled={aiOff} onClick={sendAiCommand} type="button"><Icon name="arrow" size={18} /></Button>
            </form>
          </aside>
        </div>
      )}
    </div>
  );
}

export default App;
