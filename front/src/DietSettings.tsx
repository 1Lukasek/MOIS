import { useEffect, useState, type FormEvent } from "react";
import {
  ApiError,
  getDietSettings,
  getFoodAllergens,
  getNutritionTargets,
  saveDietSettings,
  type NutritionTargets,
  type ProfileDiet,
} from "./api";
import { Button, Icon } from "./ui";

type DietOption = "standard" | "vegetarian" | "vegan" | "low-carb";
type DietForm = {
  dietType: DietOption;
  mealsPerDay: number;
  allergies: string[];
  avoidedFoods: string;
  preferredProteins: string[];
};

const proteinOptions = [
  "Kuřecí maso",
  "Ryby",
  "Hovězí maso",
  "Vejce",
  "Mléčné výrobky",
  "Luštěniny",
];

const defaultForm: DietForm = {
  dietType: "standard",
  mealsPerDay: 5,
  allergies: [],
  avoidedFoods: "",
  preferredProteins: ["Kuřecí maso", "Ryby", "Vejce", "Mléčné výrobky"],
};

function dietOption(value: string | null): DietOption {
  const normalized = value?.toLocaleLowerCase("cs-CZ") ?? "";
  if (normalized.includes("vegan")) return "vegan";
  if (normalized.includes("vegetari")) return "vegetarian";
  if (normalized.includes("low carb") || normalized.includes("low-carb")) return "low-carb";
  return "standard";
}

function serverDietType(value: DietOption): string {
  switch (value) {
    case "vegetarian": return "Vegetariánské";
    case "vegan": return "Veganské";
    case "low-carb": return "Low carb";
    default: return "Bez omezení";
  }
}

function fromProfile(diet: ProfileDiet): DietForm {
  return {
    dietType: dietOption(diet.dietType),
    mealsPerDay: diet.mealsPerDay ?? defaultForm.mealsPerDay,
    allergies: diet.allergies ?? [],
    avoidedFoods: (diet.avoidedFoods ?? []).join(", "),
    preferredProteins: diet.preferredProteins ?? [],
  };
}

function legacySettings(allergens: string[]): { form: DietForm | null; error: string } {
  try {
    const stored: unknown = JSON.parse(localStorage.getItem("fitplanner-settings-nutrition") ?? "null");
    if (!Array.isArray(stored)) return { form: null, error: "" };

    const excluded = typeof stored[2] === "string"
      ? stored[2].split(",").map((value: string) => value.trim()).filter(Boolean)
      : [];
    const allergies: string[] = [];
    const avoidedFoods: string[] = [];
    for (const value of excluded) {
      const match = allergens.find((allergen) => allergen.toLocaleLowerCase("cs-CZ") === value.toLocaleLowerCase("cs-CZ"));
      if (match) {
        allergies.push(match);
      } else if (value.toLocaleLowerCase("cs-CZ") === "laktóza" && allergens.includes("mléko")) {
        allergies.push("mléko");
      } else {
        avoidedFoods.push(value);
      }
    }

    const savedMeals = Number(stored[1]);
    const proteinSelections = proteinOptions.filter((_, index) => stored[index + 3] === true);
    return {
      form: {
        dietType: dietOption(typeof stored[0] === "string" ? stored[0] : null),
        mealsPerDay: Number.isInteger(savedMeals) && savedMeals >= 3 && savedMeals <= 6
          ? savedMeals
          : defaultForm.mealsPerDay,
        allergies,
        avoidedFoods: avoidedFoods.join(", "),
        preferredProteins: proteinSelections,
      },
      error: "",
    };
  } catch {
    return {
      form: null,
      error: "Starší nastavení prohlížeče se nepodařilo načíst. Můžeš ho zadat znovu.",
    };
  }
}

function toProfile(form: DietForm): ProfileDiet {
  return {
    dietType: serverDietType(form.dietType),
    mealsPerDay: form.mealsPerDay,
    allergies: form.allergies,
    avoidedFoods: form.avoidedFoods.split(",").map((value) => value.trim()).filter(Boolean),
    preferredProteins: form.preferredProteins,
  };
}

export default function DietSettings({
  token,
  onUnauthorized,
}: {
  token: string;
  onUnauthorized: () => void;
}) {
  const [form, setForm] = useState<DietForm | null>(null);
  const [allergens, setAllergens] = useState<string[]>([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState("");
  const [targets, setTargets] = useState<NutritionTargets | null>(null);
  const [targetLoading, setTargetLoading] = useState(true);
  const [targetError, setTargetError] = useState("");

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setTargetLoading(true);
    setTargetError("");
    setTargets(null);
    Promise.all([getDietSettings(token), getFoodAllergens(token)])
      .then(([diet, availableAllergens]) => {
        if (cancelled) return;
        setAllergens(availableAllergens);
        if (diet.dietType) {
          setForm(fromProfile(diet));
          setMessage("Nastavení se načetlo z tvého účtu.");
          return;
        }
        const legacy = legacySettings(availableAllergens);
        setForm(legacy.form ?? defaultForm);
        setMessage(legacy.error || (legacy.form
          ? "Načetlo se nastavení uložené v tomto prohlížeči. Ulož ho do účtu."
          : "Preference zatím nejsou uložené."));
      })
      .catch((cause: unknown) => {
        if (cancelled) return;
        if (cause instanceof ApiError && cause.status === 401) {
          onUnauthorized();
          return;
        }
        setMessage(cause instanceof Error ? cause.message : "Stravovací preference se nepodařilo načíst.");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    getNutritionTargets(token)
      .then((result) => {
        if (!cancelled) setTargets(result);
      })
      .catch((cause: unknown) => {
        if (cancelled) return;
        if (cause instanceof ApiError && cause.status === 401) {
          onUnauthorized();
          return;
        }
        setTargetError(cause instanceof Error
          ? cause.message
          : "Denní nutriční cíl se nepodařilo načíst.");
      })
      .finally(() => {
        if (!cancelled) setTargetLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [token]);

  function update(patch: Partial<DietForm>) {
    setForm((current) => current ? { ...current, ...patch } : current);
    setMessage("");
  }

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!form) return;
    setSaving(true);
    setMessage("");
    try {
      const saved = await saveDietSettings(token, toProfile(form));
      setForm(fromProfile(saved));
      setMessage("Stravovací preference byly uložené do účtu.");
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) {
        onUnauthorized();
      } else {
        setMessage(cause instanceof Error ? cause.message : "Stravovací preference se nepodařilo uložit.");
      }
    } finally {
      setSaving(false);
    }
  }

  if (loading || !form) {
    return <article className="panel settings-panel"><p role="status">{message || "Načítám stravovací preference…"}</p></article>;
  }

  return (
    <form className="panel settings-panel" onSubmit={save}>
      <div className="settings-heading">
        <h2>Stravovací preference</h2>
        <p>Generátor je použije při výběru receptů a velikosti jídelníčku.</p>
      </div>
      <div className="nutrition-target">
        <span className="metric-icon orange"><Icon name="food" /></span>
        <div>
          <strong>{targets ? `${targets.kcal.toLocaleString("cs-CZ")} kcal / den` : "Denní nutriční cíl"}</strong>
          <small>{targets
            ? `B ${targets.proteinG} g · S ${targets.carbsG} g · T ${targets.fatG} g`
            : targetLoading
              ? "Načítám hodnoty z profilu…"
              : targetError || "Doplň osobní údaje a cíl v nastavení profilu."}</small>
        </div>
      </div>
      <div className="form-grid settings-form-gap">
        <label>
          <span>Typ stravování</span>
          <select value={form.dietType} onChange={(event) => update({ dietType: event.target.value as DietOption })}>
            <option value="standard">Bez omezení</option>
            <option value="vegetarian">Vegetariánské</option>
            <option value="vegan">Veganské</option>
            <option value="low-carb">Low carb</option>
          </select>
        </label>
        <label>
          <span>Počet jídel denně</span>
          <select value={form.mealsPerDay} onChange={(event) => update({ mealsPerDay: Number(event.target.value) })}>
            {[3, 4, 5, 6].map((count) => <option key={count} value={count}>{count}</option>)}
          </select>
        </label>
        <label className="form-wide">
          <span>Potraviny, kterým se chceš vyhnout</span>
          <input
            onChange={(event) => update({ avoidedFoods: event.target.value })}
            placeholder="Např. banán, houby"
            value={form.avoidedFoods}
          />
        </label>
      </div>
      <fieldset className="choice-section equipment">
        <legend>Alergie</legend>
        <div className="chip-options">
          {allergens.map((allergen) => (
            <label key={allergen}>
              <input
                checked={form.allergies.includes(allergen)}
                onChange={(event) => update({
                  allergies: event.target.checked
                    ? [...form.allergies, allergen]
                    : form.allergies.filter((item) => item !== allergen),
                })}
                type="checkbox"
              />
              <span><Icon name="check" size={12} />{allergen}</span>
            </label>
          ))}
        </div>
      </fieldset>
      <fieldset className="choice-section equipment">
        <legend>Preferované zdroje bílkovin</legend>
        <div className="chip-options">
          {proteinOptions.map((protein) => (
            <label key={protein}>
              <input
                checked={form.preferredProteins.includes(protein)}
                onChange={(event) => update({
                  preferredProteins: event.target.checked
                    ? [...form.preferredProteins, protein]
                    : form.preferredProteins.filter((item) => item !== protein),
                })}
                type="checkbox"
              />
              <span><Icon name="check" size={12} />{protein}</span>
            </label>
          ))}
        </div>
      </fieldset>
      <div className="flex flex-wrap items-center gap-3 mt-6">
        <Button className="accent-button" disabled={saving} type="submit">
          {saving ? "Ukládám…" : "Uložit preference"}
        </Button>
        <p className="text-sm text-slate-600" role="status">{message}</p>
      </div>
    </form>
  );
}
