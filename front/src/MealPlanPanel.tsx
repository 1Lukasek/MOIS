import { useEffect, useMemo, useRef, useState } from "react";
import {
  ApiError,
  applyMealPlan,
  generateMealPlan,
  getDietSettings,
  getGoals,
  getMealPlanPresets,
  type GeneratedMealPlan,
  type Goal,
  type MealEntry,
  type MealPlanPreset,
} from "./api";
import { Button, Icon } from "./ui";

const mealLabels = {
  BREAKFAST: "Snídaně",
  SNACK: "Svačina",
  LUNCH: "Oběd",
  DINNER: "Večeře",
} as const;

function preferredPreset(dietType: string | null, goal: Goal | null): string {
  const diet = dietType?.toLocaleLowerCase("cs-CZ") ?? "";
  if (diet.includes("vegan")) return "vegan";
  if (diet.includes("vegetari")) return "vegetarian";
  if (diet.includes("low carb") || diet.includes("low-carb")) return "low_carb";
  if (goal === "WEIGHT_LOSS") return "weight_loss";
  if (goal === "MUSCLE_GAIN") return "muscle_gain";
  return "balanced";
}

function formatMacro(value: number): string {
  return Math.round(value).toLocaleString("cs-CZ");
}

export default function MealPlanPanel({
  token,
  date,
  onUnauthorized,
  onApplied,
}: {
  token: string;
  date: string;
  onUnauthorized: () => void;
  onApplied: (entries: MealEntry[]) => void;
}) {
  const [presets, setPresets] = useState<MealPlanPreset[]>([]);
  const [goal, setGoal] = useState<Goal | null>(null);
  const [mealsPerDay, setMealsPerDay] = useState<number | null>(null);
  const [presetId, setPresetId] = useState("");
  const [open, setOpen] = useState(false);
  const [loadingPresets, setLoadingPresets] = useState(true);
  const [generating, setGenerating] = useState(false);
  const [applying, setApplying] = useState(false);
  const [plan, setPlan] = useState<GeneratedMealPlan | null>(null);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const activeDate = useRef(date);
  activeDate.current = date;

  const compatiblePresets = useMemo(
    () => presets.filter((preset) => preset.goal == null || preset.goal === goal),
    [presets, goal],
  );

  useEffect(() => {
    let cancelled = false;
    setLoadingPresets(true);
    Promise.all([getMealPlanPresets(token), getGoals(token), getDietSettings(token)])
      .then(([availablePresets, goals, diet]) => {
        if (cancelled) return;
        const compatible = availablePresets.filter(
          (preset) => preset.goal == null || preset.goal === goals.goal,
        );
        setPresets(availablePresets);
        setGoal(goals.goal);
        setMealsPerDay(diet.mealsPerDay);
        const suggested = preferredPreset(diet.dietType, goals.goal);
        setPresetId(compatible.some((preset) => preset.id === suggested)
          ? suggested
          : compatible.find((preset) => preset.id === "balanced")?.id ?? compatible[0]?.id ?? "");
      })
      .catch((cause: unknown) => {
        if (cancelled) return;
        if (cause instanceof ApiError && cause.status === 401) {
          onUnauthorized();
        } else {
          setError(cause instanceof Error ? cause.message : "Presety jídelníčků se nepodařilo načíst.");
        }
      })
      .finally(() => {
        if (!cancelled) setLoadingPresets(false);
      });
    return () => {
      cancelled = true;
    };
  }, [token]);

  useEffect(() => {
    setPlan(null);
    setNotice("");
  }, [date]);

  async function generate() {
    if (!presetId) return;
    const requestedDate = date;
    setGenerating(true);
    setError("");
    setNotice("");
    try {
      const generated = await generateMealPlan(token, {
        preset: presetId,
        date: requestedDate,
        mealsPerDay: mealsPerDay ?? undefined,
      });
      if (activeDate.current === requestedDate) setPlan(generated);
    } catch (cause) {
      if (activeDate.current !== requestedDate) return;
      if (cause instanceof ApiError && cause.status === 401) {
        onUnauthorized();
      } else {
        setError(cause instanceof Error ? cause.message : "Jídelníček se nepodařilo vygenerovat.");
      }
    } finally {
      setGenerating(false);
    }
  }

  async function addToAgenda() {
    if (!plan) return;
    const planDate = plan.date;
    setApplying(true);
    setError("");
    try {
      const entries = await applyMealPlan(token, {
        preset: plan.presetId,
        date: planDate,
        mealsPerDay: plan.meals.length,
      });
      if (activeDate.current !== planDate) return;
      onApplied(entries);
      setPlan(null);
      setOpen(false);
      setNotice("Vygenerovaná jídla byla přidána do agendy.");
    } catch (cause) {
      if (activeDate.current !== planDate) return;
      if (cause instanceof ApiError && cause.status === 401) {
        onUnauthorized();
      } else {
        setError(cause instanceof Error ? cause.message : "Jídla se nepodařilo přidat do agendy.");
      }
    } finally {
      setApplying(false);
    }
  }

  return (
    <div className="meal-plan-generator">
      <Button className="outline-small" disabled={loadingPresets} onClick={() => setOpen((value) => !value)}>
        <Icon name="sparkles" size={16} />
        {open ? "Zavřít generátor" : "Vygenerovat jídelníček"}
      </Button>
      {notice && <p className="mt-3 text-sm text-green-700" role="status">{notice}</p>}
      {open && (
        <div className="meal-plan-generator-panel">
          <div className="meal-plan-generator-controls">
            <label>
              <span>Preset jídelníčku</span>
              <select
                disabled={loadingPresets || compatiblePresets.length === 0}
                onChange={(event) => {
                  setPresetId(event.target.value);
                  setPlan(null);
                  setError("");
                }}
                value={presetId}
              >
                {compatiblePresets.map((preset) => (
                  <option key={preset.id} value={preset.id}>{preset.name}</option>
                ))}
              </select>
            </label>
            <Button className="accent-button" disabled={loadingPresets || generating || !presetId} onClick={generate}>
              {generating ? "Generuji…" : plan ? "Vygenerovat znovu" : "Vytvořit návrh"}
            </Button>
          </div>
          <p className="meal-plan-generator-hint">
            {mealsPerDay
              ? `Návrh respektuje tvůj počet ${mealsPerDay} jídel denně, typ stravování, alergie, vynechávané potraviny a oblíbené bílkoviny.`
              : "Návrh respektuje uložený typ stravování, alergie, vynechávané potraviny a oblíbené bílkoviny."}
          </p>
          {error && <p className="plan-error" role="alert">{error}</p>}
          {plan && (
            <div className="meal-plan-preview">
              <div className="meal-plan-preview-heading">
                <div>
                  <span className="section-label">{plan.presetName}</span>
                  <h3>Návrh pro vybraný den</h3>
                </div>
                <strong>{formatMacro(plan.total.kcal)} / {formatMacro(plan.target.kcal)} kcal</strong>
              </div>
              <div className="meal-plan-preview-list">
                {plan.meals.map((meal) => (
                  <article className="meal-plan-preview-row" key={`${meal.order}-${meal.recipeId}`}>
                    <div className="meal-plan-preview-title">
                      <span className={`meal-icon meal-${(meal.order - 1) % 4}`}><Icon name="food" size={16} /></span>
                      <div>
                        <small>{mealLabels[meal.mealType]} · {meal.preparationMinutes} min</small>
                        <strong>{meal.name}</strong>
                      </div>
                      <b>{formatMacro(meal.nutrition.kcal)} kcal</b>
                    </div>
                    <p>{meal.description}</p>
                    <small className="meal-plan-ingredients">
                      {meal.ingredients.map((ingredient) => `${ingredient.name} ${Math.round(ingredient.grams)} g`).join(" · ")}
                    </small>
                  </article>
                ))}
              </div>
              <div className="meal-plan-preview-footer">
                <span>B {formatMacro(plan.total.proteinG)} g · S {formatMacro(plan.total.carbsG)} g · T {formatMacro(plan.total.fatG)} g</span>
                <Button className="accent-button" disabled={applying} onClick={addToAgenda}>
                  {applying ? "Přidávám…" : "Přidat návrh do agendy"}
                </Button>
              </div>
            </div>
          )}
        </div>
      )}
    </div>
  );
}
