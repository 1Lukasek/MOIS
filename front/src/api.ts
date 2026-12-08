export type AuthSession = {
  token: string;
  expiresAt: string;
};

export type ProfileGender = "MALE" | "FEMALE" | "OTHER";

export type ProfilePersonal = {
  firstName: string;
  lastName: string;
  email: string;
  birthDate: string | null;
  gender: ProfileGender | null;
  heightCm: number | null;
  weightKg: number | null;
};

export type FoodSearchResult = {
  code: string;
  name: string;
  brand: string | null;
  quantity: string | null;
};

export type Food = FoodSearchResult & {
  kcal: number;
  proteinG: number;
  carbsG: number;
  fatG: number;
  allergens: string[];
};

export type MealType = "BREAKFAST" | "SNACK" | "LUNCH" | "DINNER";

export type ProfileDiet = {
  dietType: string | null;
  mealsPerDay: number | null;
  allergies: string[];
  avoidedFoods: string[];
  preferredProteins: string[];
};

export type MealPlanPreset = {
  id: string;
  name: string;
  description: string;
  goal: Goal | null;
  diet: string;
  defaultMealsPerDay: number;
};

export type MealPlanNutrition = {
  kcal: number;
  proteinG: number;
  carbsG: number;
  fatG: number;
  fiberG: number;
};

export type NutritionTargets = {
  kcal: number;
  proteinG: number;
  carbsG: number;
  fatG: number;
};

export type GeneratedMealPlan = {
  presetId: string;
  presetName: string;
  date: string;
  target: { kcal: number; proteinG: number; carbsG: number; fatG: number };
  meals: {
    order: number;
    mealType: MealType;
    recipeId: string;
    name: string;
    description: string;
    preparationMinutes: number;
    ingredients: {
      foodId: string;
      name: string;
      grams: number;
      allergens: string[];
      nutrition: MealPlanNutrition;
    }[];
    nutrition: MealPlanNutrition;
  }[];
  total: MealPlanNutrition;
};

export type MealEntry = {
  id: number;
  date: string;
  mealType: MealType;
  time: string;
  foodCode: string;
  foodName: string;
  brand: string | null;
  amountGrams: number;
  kcal: number;
  proteinG: number;
  carbsG: number;
  fatG: number;
};

export type CreateMealRequest = {
  date: string;
  mealType: MealType;
  time: string;
  foodCode: string;
  amountGrams: number;
};

export type PageResponse<T> = {
  items: T[];
  page: number;
  size: number;
  total: number;
};

/** Category, muscle or equipment of the exercise catalog (names are Czech). */
export type Named = {
  id: number;
  name: string;
};

export type ExerciseSummary = {
  id: number;
  name: string;
  category: Named | null;
  muscles: Named[];
  musclesSecondary: Named[];
  equipment: Named[];
};

/** description is plain Czech text (English if not translated yet), one paragraph or list item per line. */
export type ExerciseDetail = ExerciseSummary & {
  description: string | null;
};

export type ExerciseFilters = {
  categories: Named[];
  muscles: Named[];
  equipment: Named[];
};

export type ExerciseSearch = {
  q?: string;
  categoryId?: number | null;
  muscleId?: number | null;
  equipmentId?: number | null;
  page?: number;
  size?: number;
};

export type Goal = "MUSCLE_GAIN" | "WEIGHT_LOSS" | "MAINTENANCE" | "FITNESS";

export type ExperienceLevel = "BEGINNER" | "INTERMEDIATE" | "ADVANCED";

/** Training settings of the profile. goal, level, workoutsPerWeek and workoutMinutes are null until first saved. */
export type ProfileGoals = {
  goal: Goal | null;
  level: ExperienceLevel | null;
  workoutsPerWeek: number | null;
  targetWeightKg: number | null;
  workoutMinutes: number | null;
  /** Ids of wger equipment (exercises module). */
  equipmentIds: number[];
  /** Gym with machines, which wger equipment cannot express. */
  gymAccess: boolean;
};

export type ExerciseRole = "MAIN" | "ACCESSORY" | "TIMED" | "CARDIO";

export type PlanSource = "GENERATED" | "MANUAL";

/** REPS = sets x reps, TIMED = sets x seconds, CARDIO = one block of minutes. */
export type ExerciseKind = "REPS" | "TIMED" | "CARDIO";

export type Direction = "UP" | "DOWN";

/** id identifies the item in its workout. Reps are null for TIMED and CARDIO. durationSeconds is per set (TIMED) or the whole block (CARDIO). */
export type PlanExercise = {
  id: number;
  exerciseId: number;
  name: string;
  muscles: string[];
  role: ExerciseRole;
  sets: number;
  repsMin: number | null;
  repsMax: number | null;
  restSeconds: number;
  durationSeconds: number | null;
};

/** weekday is ISO (1 = Monday), one workout per day. type and focus are null unless set by the plan or user. locked = it is today's workout and an exercise of it is ticked off, so it can't be changed until the ticks are taken back or the day ends. */
export type PlanDay = {
  id: number;
  index: number;
  weekday: number;
  type: string | null;
  title: string;
  focus: string | null;
  estimatedMinutes: number;
  locked: boolean;
  exercises: PlanExercise[];
};

/** The user's current plan. Workouts come sorted by weekday. level, goal, daysPerWeek, workoutMinutes and setup are the settings a generated plan was made from, null on manual plans. */
export type TrainingPlan = {
  id: number;
  source: PlanSource;
  createdAt: string;
  level: ExperienceLevel | null;
  goal: Goal | null;
  daysPerWeek: number | null;
  workoutMinutes: number | null;
  setup: string | null;
  setupTitle: string | null;
  days: PlanDay[];
};

/** Settings a plan is generated from, same meaning as the goals of the profile. */
export type PlanSettings = {
  goal: Goal;
  level: ExperienceLevel;
  workoutsPerWeek: number;
  workoutMinutes: number;
  equipmentIds: number[];
  gymAccess: boolean;
};

/** What happens to the plan a new plan replaces: it ends and goes to the history, it ends and a copy is saved too, or it is deleted. */
export type PreviousPlan = "FINISH" | "SAVE" | "DELETE";

/**
 * The new plan replaces the current one. It is a copy of the saved or finished plan fromPlanId, or is rebuilt from the
 * workouts recorded in the week of fromWeek (any date in it), or is empty (a manual plan), or is generated from settings
 * (or the profile when null), in this order. previous defaults to FINISH, savedName names the saved copy.
 */
export type CreatePlanRequest = {
  empty: boolean;
  settings: PlanSettings | null;
  fromPlanId?: number | null;
  fromWeek?: string | null;
  previous?: PreviousPlan;
  savedName?: string | null;
};

/** A saved or followed plan in the lists. name is set on saved plans, workoutTitles are in weekday order, workoutsDone counts the workouts recorded from the plan. */
export type PlanSummary = {
  id: number;
  name: string | null;
  source: PlanSource;
  createdAt: string;
  endedAt: string | null;
  level: ExperienceLevel | null;
  goal: Goal | null;
  daysPerWeek: number | null;
  workoutMinutes: number | null;
  setupTitle: string | null;
  workoutTitles: string[];
  workoutsDone: number;
};

/** A past week with recorded workouts, weekStart is its Monday (YYYY-MM-DD). */
export type WeekSummary = { weekStart: string; workouts: number; titles: string[] };

/** What can start a new plan: saved plans, followed ones (latest first) and past weeks. */
export type Library = { saved: PlanSummary[]; finished: PlanSummary[]; weeks: WeekSummary[] };

/** One workout of the history. setsDone adds up the planned sets of the exercises that were ticked off. */
export type HistoryEntry = {
  id: number;
  date: string;
  title: string;
  exercisesDone: number;
  exercisesTotal: number;
  setsDone: number;
  volumeKg: number;
};

export type WorkoutRequest = {
  name: string;
  weekday: number;
  focus: string | null;
};

/** Required fields depend on the exercise: reps, or durationSeconds (and sets unless cardio). */
export type Prescription = {
  sets: number | null;
  repsMin: number | null;
  repsMax: number | null;
  restSeconds: number | null;
  durationSeconds: number | null;
};

export type AddExerciseRequest = {
  exerciseId: number;
  kind: ExerciseKind;
  prescription: Prescription;
};

export class ApiError extends Error {
  constructor(
    message: string,
    readonly status?: number,
  ) {
    super(message);
    this.name = "ApiError";
  }
}

async function request<T>(
  path: string,
  token?: string,
  options: RequestInit = {},
): Promise<T> {
  const headers = new Headers(options.headers);
  headers.set("Accept", "application/json");
  if (options.body !== undefined) headers.set("Content-Type", "application/json");
  if (token) headers.set("Authorization", `Bearer ${token}`);

  let response: Response;
  try {
    response = await fetch(path, { ...options, headers });
  } catch {
    throw new ApiError("Server se nepodařilo kontaktovat. Zkontroluj připojení.");
  }

  const text = await response.text();
  let body: unknown;
  if (text) {
    try {
      body = JSON.parse(text);
    } catch {
      body = text;
    }
  }

  if (!response.ok) {
    const message =
      typeof body === "object" && body !== null && "message" in body &&
      typeof body.message === "string"
        ? body.message
        : response.status === 401
          ? "Přihlášení vypršelo. Přihlas se znovu."
          : `Požadavek selhal (${response.status}).`;
    throw new ApiError(message, response.status);
  }

  return body as T;
}

export function login(email: string, password: string): Promise<AuthSession> {
  return request("/api/auth/login", undefined, {
    method: "POST",
    body: JSON.stringify({ email, password }),
  });
}

export function register(
  firstName: string,
  lastName: string,
  email: string,
  password: string,
): Promise<AuthSession> {
  return request("/api/auth/register", undefined, {
    method: "POST",
    body: JSON.stringify({ firstName, lastName, email, password }),
  });
}

/** Signs out the other devices; the returned session keeps this one signed in. */
export function changePassword(token: string, currentPassword: string, newPassword: string): Promise<AuthSession> {
  return request("/api/account/password", token, json("PUT", { currentPassword, newPassword }));
}

export function deleteAccount(token: string, password: string): Promise<void> {
  return request("/api/account", token, json("DELETE", { password }));
}

export async function searchFoods(
  token: string,
  query: string,
): Promise<FoodSearchResult[]> {
  const params = new URLSearchParams({ page: "0", size: "20" });
  if (query.trim()) params.set("q", query.trim());
  const result = await request<PageResponse<FoodSearchResult>>(
    `/api/foods?${params.toString()}`,
    token,
  );
  return result.items;
}

export function getFood(token: string, code: string): Promise<Food> {
  return request(`/api/foods/${encodeURIComponent(code)}`, token);
}

export function searchExercises(
  token: string,
  search: ExerciseSearch,
): Promise<PageResponse<ExerciseSummary>> {
  const params = new URLSearchParams({
    page: String(search.page ?? 0),
    size: String(search.size ?? 20),
  });
  if (search.q?.trim()) params.set("q", search.q.trim());
  if (search.categoryId != null) params.set("categoryId", String(search.categoryId));
  if (search.muscleId != null) params.set("muscleId", String(search.muscleId));
  if (search.equipmentId != null) params.set("equipmentId", String(search.equipmentId));
  return request(`/api/exercises?${params.toString()}`, token);
}

export function getExerciseFilters(token: string): Promise<ExerciseFilters> {
  return request("/api/exercises/filters", token);
}

export function getExercise(token: string, id: number): Promise<ExerciseDetail> {
  return request(`/api/exercises/${id}`, token);
}

export function getGoals(token: string): Promise<ProfileGoals> {
  return request<{ goals: ProfileGoals }>("/api/profile", token).then((profile) => profile.goals);
}

export function getNutritionTargets(token: string): Promise<NutritionTargets> {
  return request("/api/nutrition/targets", token);
}

export function getPersonalSettings(token: string): Promise<ProfilePersonal> {
  return request<{ personal: ProfilePersonal }>("/api/profile", token).then((profile) => profile.personal);
}

export function savePersonalSettings(token: string, personal: ProfilePersonal): Promise<ProfilePersonal> {
  return request<{ personal: ProfilePersonal }>("/api/profile/personal", token, json("PUT", personal))
    .then((profile) => profile.personal);
}

export function saveGoals(token: string, goals: ProfileGoals): Promise<ProfileGoals> {
  return request<{ goals: ProfileGoals }>("/api/profile/goals", token, {
    method: "PUT",
    body: JSON.stringify(goals),
  }).then((profile) => profile.goals);
}

export function getDietSettings(token: string): Promise<ProfileDiet> {
  return request<{ diet: ProfileDiet }>("/api/profile", token).then((profile) => profile.diet);
}

export function saveDietSettings(token: string, diet: ProfileDiet): Promise<ProfileDiet> {
  return request<{ diet: ProfileDiet }>("/api/profile/diet", token, json("PUT", diet))
    .then((profile) => profile.diet);
}

export function getFoodAllergens(token: string): Promise<string[]> {
  return request("/api/foods/allergens", token);
}

const planPath = "/api/training/plan";

function json(method: string, body: unknown): RequestInit {
  return { method, body: JSON.stringify(body) };
}

/** The current plan, or null when the user has none. */
export async function getPlan(token: string): Promise<TrainingPlan | null> {
  try {
    return await request<TrainingPlan>(planPath, token);
  } catch (cause) {
    if (cause instanceof ApiError && cause.status === 404) return null;
    throw cause;
  }
}

/** The new plan replaces the current one, which stays stored but is no longer shown. */
export function createPlan(token: string, body: CreatePlanRequest): Promise<TrainingPlan> {
  return request(planPath, token, json("POST", body));
}

export function deletePlan(token: string): Promise<void> {
  return request(planPath, token, { method: "DELETE" });
}

export function getLibrary(token: string): Promise<Library> {
  return request("/api/training/library", token);
}

/** Saves a copy of the current plan for later. */
export function saveCurrentPlan(token: string, name: string | null): Promise<PlanSummary> {
  return request("/api/training/library", token, json("POST", { name }));
}

/** Removes a saved or followed plan from the lists, it stays stored. */
export function removeFromLibrary(token: string, planId: number): Promise<void> {
  return request(`/api/training/library/${planId}`, token, { method: "DELETE" });
}

/** The workouts the user has done, the latest first. */
export function getHistory(token: string, page: number, size: number): Promise<PageResponse<HistoryEntry>> {
  return request(`/api/training/history?${new URLSearchParams({ page: String(page), size: String(size) }).toString()}`, token);
}

/** A workout as it was planned that day, with what was ticked off. */
export function getHistoryRecord(token: string, id: number): Promise<WorkoutRecord> {
  return request(`/api/training/history/${id}`, token);
}

/** Removes the record, like taking back all of its ticks. */
export function deleteHistoryRecord(token: string, id: number): Promise<void> {
  return request(`/api/training/history/${id}`, token, { method: "DELETE" });
}

export function addWorkout(token: string, body: WorkoutRequest): Promise<TrainingPlan> {
  return request(`${planPath}/days`, token, json("POST", body));
}

export function updateWorkout(token: string, dayId: number, body: WorkoutRequest): Promise<TrainingPlan> {
  return request(`${planPath}/days/${dayId}`, token, json("PUT", body));
}

export function deleteWorkout(token: string, dayId: number): Promise<TrainingPlan> {
  return request(`${planPath}/days/${dayId}`, token, { method: "DELETE" });
}

export function addPlanExercise(token: string, dayId: number, body: AddExerciseRequest): Promise<TrainingPlan> {
  return request(`${planPath}/days/${dayId}/exercises`, token, json("POST", body));
}

export function updatePlanExercise(
  token: string,
  dayId: number,
  itemId: number,
  prescription: Prescription,
): Promise<TrainingPlan> {
  return request(`${planPath}/days/${dayId}/exercises/${itemId}`, token, json("PUT", { prescription }));
}

export function deletePlanExercise(token: string, dayId: number, itemId: number): Promise<TrainingPlan> {
  return request(`${planPath}/days/${dayId}/exercises/${itemId}`, token, { method: "DELETE" });
}

/** Swaps the exercise with its neighbour; at either end nothing changes. */
export function movePlanExercise(
  token: string,
  dayId: number,
  itemId: number,
  direction: Direction,
): Promise<TrainingPlan> {
  return request(`${planPath}/days/${dayId}/exercises/${itemId}/move`, token, json("POST", { direction }));
}

/** A set the user logged: how many reps with how many kg (null weight = body weight only). */
export type LoggedSet = { number: number; reps: number; weightKg: number | null };

export type BestType = "WEIGHT" | "ONE_REP_MAX" | "REPS";

/** A personal best set in a workout: value beats previous, the best of all the earlier days. */
export type PersonalBest = { type: BestType; value: number; previous: number };

/** How hard the user found an exercise. */
export type Effort = "EASY" | "OK" | "HARD" | "TOO_HARD";

/**
 * An exercise of a workout record as it was planned that day. exercise.id is the plan exercise it was copied from, the id
 * ticking refers to. sets are what the user logged (empty when it is only ticked), bests the personal bests those sets
 * set. effort is how hard it was (null = not said), next what to try next time (null without sets, or once done again),
 * nextSeconds the same for a ticked timed exercise.
 */
export type LoggedExercise = {
  exercise: PlanExercise;
  done: boolean;
  sets: LoggedSet[];
  bests: PersonalBest[];
  effort: Effort | null;
  next: LoadSuggestion | null;
  nextSeconds: number | null;
};

/** The seconds per set to aim for in a timed exercise, the seconds in the plan and how hard it was the last time. */
export type TimedTarget = { seconds: number; plannedSeconds: number; lastEffort: Effort | null };

/** A workout as it was done on a date, kept apart from the plan: later changes to the plan don't touch it. planDayId is the plan workout it was copied from. volumeKg is reps times weight over the logged sets. */
export type WorkoutRecord = {
  id: number;
  date: string;
  planDayId: number | null;
  title: string;
  estimatedMinutes: number;
  volumeKg: number;
  exercises: LoggedExercise[];
};

/** One set to log: reps and the weight in kg (null for body weight only). */
export type SetInput = { reps: number; weightKg: number | null };

/** The sets to try next (double progression). stepKg is the weight added or taken off, null when it stays. */
export type LoadSuggestion = {
  change: "INCREASE" | "EASY" | "MORE_REPS" | "ALL_SETS" | "RETRY" | "REPEAT" | "DECREASE" | "TOO_HARD";
  stepKg: number | null;
  sets: LoggedSet[];
};

/** What the user did in an exercise the last time before a day; date and suggestion are null if never. */
export type LastSets = { date: string | null; sets: LoggedSet[]; suggestion: LoadSuggestion | null };

/**
 * What is ticked off on date (ids of plan exercises), the record of that day (null while nothing is ticked) and the week
 * of that date: days planned and workouts fully ticked. targets, by plan exercise id: timed exercises whose time for the
 * day differs from the plan.
 */
export type DayProgress = {
  date: string;
  doneItemIds: number[];
  weekPlanned: number;
  weekCompleted: number;
  record: WorkoutRecord | null;
  targets: Record<number, TimedTarget>;
};

const progressPath = "/api/training/progress";

export function getProgress(token: string, date: string): Promise<DayProgress> {
  return request(`${progressPath}?${new URLSearchParams({ date }).toString()}`, token);
}

/** Ticks or unticks a plan exercise on a day (its own weekday, not a future one). */
export function markExerciseDone(token: string, itemId: number, date: string, done: boolean): Promise<DayProgress> {
  return request(
    `${progressPath}/${itemId}?${new URLSearchParams({ date }).toString()}`,
    token,
    json("PUT", { done }),
  );
}

/** Takes back every tick of the day: its record is removed and the workout is unlocked. */
export function clearProgress(token: string, date: string): Promise<DayProgress> {
  return request(`${progressPath}?${new URLSearchParams({ date }).toString()}`, token, { method: "DELETE" });
}

/** Logs the sets of a plan exercise on a day, replacing the ones logged before. It also ticks the exercise off. */
export function logSets(token: string, itemId: number, date: string, sets: SetInput[],
  effort: Effort | null): Promise<DayProgress> {
  return request(`${progressPath}/${itemId}/sets?${new URLSearchParams({ date }).toString()}`, token,
    json("PUT", { sets, effort }));
}

/** How hard a timed plan exercise was on a day (null takes it back). It also ticks the exercise off. */
export function rateExercise(token: string, itemId: number, date: string, effort: Effort | null): Promise<DayProgress> {
  return request(`${progressPath}/${itemId}/effort?${new URLSearchParams({ date }).toString()}`, token,
    json("PUT", { effort }));
}

/** What the user did in the wger exercise the last time before a day, and what to try with the planned sets and reps. */
export function getLastSets(token: string, exerciseId: number, before: string,
  planned: { sets: number; repsMin: number; repsMax: number }): Promise<LastSets> {
  const query = new URLSearchParams({
    exerciseId: String(exerciseId),
    before,
    sets: String(planned.sets),
    repsMin: String(planned.repsMin),
    repsMax: String(planned.repsMax),
  });
  return request(`${progressPath}/last-sets?${query.toString()}`, token);
}

/** One recorded workout; complete = every exercise was ticked off. */
export type WorkoutStat = { date: string; complete: boolean; volumeKg: number };

/** What a day's sets of an exercise reached; 0 where there was no such set (topReps: body weight only). */
export type ExercisePoint = { date: string; topWeightKg: number; oneRepMaxKg: number; topReps: number; volumeKg: number };

export type ExerciseStat = { exerciseId: number; name: string; days: ExercisePoint[] };

export type RecordEvent = PersonalBest & { date: string; exerciseId: number };

/** Everything the statistics page needs about the workouts, from all the records, oldest first. */
export type TrainingStatistics = { workouts: WorkoutStat[]; exercises: ExerciseStat[]; records: RecordEvent[] };

export function getTrainingStatistics(token: string): Promise<TrainingStatistics> {
  return request("/api/training/statistics", token);
}

/** currentKg and targetKg are the weight and goal weight of the profile, entries what was recorded, oldest first. */
export type WeightHistory = {
  currentKg: number | null;
  targetKg: number | null;
  entries: { date: string; weightKg: number }[];
};

export function getWeightHistory(token: string): Promise<WeightHistory> {
  return request("/api/profile/weight", token);
}

/** Records the weight of today and makes it the current one in the profile. */
export function logWeight(token: string, date: string, weightKg: number): Promise<WeightHistory> {
  return request("/api/profile/weight", token, json("PUT", { date, weightKg }));
}

export function getMeals(token: string, date: string): Promise<MealEntry[]> {
  const params = new URLSearchParams({ date });
  return request(`/api/meals?${params.toString()}`, token);
}

export function getMealPlanPresets(token: string): Promise<MealPlanPreset[]> {
  return request("/api/meals/presets", token);
}

export function generateMealPlan(
  token: string,
  requestOptions: { preset: string; date: string; mealsPerDay?: number },
): Promise<GeneratedMealPlan> {
  const params = new URLSearchParams({ preset: requestOptions.preset, date: requestOptions.date });
  if (requestOptions.mealsPerDay != null) params.set("mealsPerDay", String(requestOptions.mealsPerDay));
  return request(`/api/meals/plan?${params.toString()}`, token);
}

export function applyMealPlan(
  token: string,
  requestBody: { preset: string; date: string; mealsPerDay?: number },
): Promise<MealEntry[]> {
  return request("/api/meals/plan", token, json("POST", requestBody));
}

export function createMeal(
  token: string,
  meal: CreateMealRequest,
): Promise<MealEntry> {
  return request("/api/meals", token, {
    method: "POST",
    body: JSON.stringify(meal),
  });
}

export function deleteMeal(token: string, mealId: number): Promise<void> {
  return request(`/api/meals/${mealId}`, token, { method: "DELETE" });
}

/** A message of the conversation; the server keeps none, so the last ones are sent again with every question. */
export type AiHistoryMessage = {
  role: "user" | "assistant";
  text: string;
};

export type AiChatRequest = {
  message: string;
  selectedDate: string;
  history: AiHistoryMessage[];
};

/** One change in the form /api/ai/apply takes it. The client does not read it, it only sends it back. */
export type AiAction = { type: string; [field: string]: unknown };

/** summary is the line the user reads before confirming. */
export type AiProposedAction = {
  action: AiAction;
  summary: string;
};

/** The assistant only suggests changes (proposal, empty when it just answers): none is made before it is confirmed. */
export type AiChatResponse = {
  reply: string;
  proposal: AiProposedAction[];
};

export type AiApplyResponse = {
  applied: number;
  planUpdated: boolean;
  mealsUpdated: boolean;
};

/** configured is false while the assistant has no key for the model, so it cannot answer. */
export function getAiStatus(token: string): Promise<{ configured: boolean }> {
  return request("/api/ai/status", token);
}

export function sendAiMessage(
  token: string,
  body: AiChatRequest,
): Promise<AiChatResponse> {
  return request("/api/ai/chat", token, json("POST", body));
}

/** Makes the confirmed changes, all together or none. */
export function applyAiProposal(token: string, actions: AiAction[]): Promise<AiApplyResponse> {
  return request("/api/ai/apply", token, json("POST", { actions }));
}