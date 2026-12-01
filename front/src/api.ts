export type AuthSession = {
  token: string;
  expiresAt: string;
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

/** Reps are null for TIMED and CARDIO. durationSeconds is per set (TIMED) or the whole block (CARDIO). */
export type PlanExercise = {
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

/** weekday is ISO (1 = Monday), index the 1-based position in the week. */
export type PlanDay = {
  index: number;
  weekday: number;
  type: string;
  title: string;
  estimatedMinutes: number;
  exercises: PlanExercise[];
};

/** level, goal, daysPerWeek and workoutMinutes are the settings the plan was generated from. */
export type TrainingPlan = {
  id: number;
  createdAt: string;
  level: ExperienceLevel;
  goal: Goal;
  daysPerWeek: number;
  workoutMinutes: number;
  setup: string;
  setupTitle: string;
  days: PlanDay[];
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

export function saveGoals(token: string, goals: ProfileGoals): Promise<ProfileGoals> {
  return request<{ goals: ProfileGoals }>("/api/profile/goals", token, {
    method: "PUT",
    body: JSON.stringify(goals),
  }).then((profile) => profile.goals);
}

/** The active plan, or null if the user has none yet. */
export async function getTrainingPlan(token: string): Promise<TrainingPlan | null> {
  try {
    return await request<TrainingPlan>("/api/training/plan", token);
  } catch (cause) {
    if (cause instanceof ApiError && cause.status === 404) return null;
    throw cause;
  }
}

/** Generates a new plan from the saved profile; the previous plan is archived. */
export function generateTrainingPlan(token: string): Promise<TrainingPlan> {
  return request("/api/training/plan", token, { method: "POST" });
}

export function getMeals(token: string, date: string): Promise<MealEntry[]> {
  const params = new URLSearchParams({ date });
  return request(`/api/meals?${params.toString()}`, token);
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
