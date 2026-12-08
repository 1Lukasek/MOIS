import { useEffect, useState, type FormEvent } from "react";
import {
  ApiError,
  getPersonalSettings,
  savePersonalSettings,
  type ProfileGender,
  type ProfilePersonal,
} from "./api";
import { Button } from "./ui";

type PersonalForm = {
  firstName: string;
  lastName: string;
  email: string;
  birthDate: string;
  gender: ProfileGender | "";
  heightCm: string;
  weightKg: string;
};

function toForm(personal: ProfilePersonal): PersonalForm {
  return {
    firstName: personal.firstName,
    lastName: personal.lastName,
    email: personal.email,
    birthDate: personal.birthDate ?? "",
    gender: personal.gender ?? "",
    heightCm: personal.heightCm == null ? "" : String(personal.heightCm),
    weightKg: personal.weightKg == null ? "" : String(personal.weightKg),
  };
}

function toPersonal(form: PersonalForm & { gender: ProfileGender }): ProfilePersonal {
  return {
    firstName: form.firstName.trim(),
    lastName: form.lastName.trim(),
    email: form.email.trim(),
    birthDate: form.birthDate,
    gender: form.gender,
    heightCm: Number(form.heightCm),
    weightKg: Number(form.weightKg.replace(",", ".")),
  };
}

function localDateString(date: Date): string {
  const localDate = new Date(date);
  localDate.setMinutes(localDate.getMinutes() - localDate.getTimezoneOffset());
  return localDate.toISOString().slice(0, 10);
}

export default function PersonalSettings({
  token,
  onUnauthorized,
  onSaved,
}: {
  token: string;
  onUnauthorized: () => void;
  /** The saved data, for the name and the initials shown elsewhere. */
  onSaved: (personal: ProfilePersonal) => void;
}) {
  const [form, setForm] = useState<PersonalForm | null>(null);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState("");

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    getPersonalSettings(token)
      .then((personal) => {
        if (cancelled) return;
        setForm(toForm(personal));
      })
      .catch((cause: unknown) => {
        if (cancelled) return;
        if (cause instanceof ApiError && cause.status === 401) {
          onUnauthorized();
          return;
        }
        setMessage(cause instanceof Error ? cause.message : "Osobní údaje se nepodařilo načíst.");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [token]);

  function update(patch: Partial<PersonalForm>) {
    setForm((current) => current ? { ...current, ...patch } : current);
    setMessage("");
  }

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!form) return;
    if (!form.gender) {
      setMessage("Vyber pohlaví.");
      return;
    }
    setSaving(true);
    setMessage("");
    try {
      const saved = await savePersonalSettings(token, toPersonal(form));
      setForm(toForm(saved));
      onSaved(saved);
      setMessage("Osobní údaje byly uložené do účtu.");
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) {
        onUnauthorized();
      } else {
        setMessage(cause instanceof Error ? cause.message : "Osobní údaje se nepodařilo uložit.");
      }
    } finally {
      setSaving(false);
    }
  }

  if (loading || !form) {
    return <article className="panel settings-panel"><p role="status">{message || "Načítám osobní údaje…"}</p></article>;
  }

  const initials = `${form.firstName.trim().charAt(0)}${form.lastName.trim().charAt(0)}`.toLocaleUpperCase("cs-CZ");

  return (
    <form className="panel settings-panel" onSubmit={save}>
      <div className="settings-heading">
        <div><h2>Osobní údaje</h2><p>Údaje se uloží k tvému účtu a použijí se při výpočtu nutričního cíle.</p></div>
      </div>
      <div className="profile-editor">
        <span className="settings-avatar">{initials || "?"}</span>
        <div><strong>{form.firstName} {form.lastName}</strong><small>Profilové údaje účtu</small></div>
      </div>
      <div className="form-grid">
        <label>
          <span>Jméno</span>
          <input maxLength={100} onChange={(event) => update({ firstName: event.target.value })} required value={form.firstName} />
        </label>
        <label>
          <span>Příjmení</span>
          <input maxLength={100} onChange={(event) => update({ lastName: event.target.value })} required value={form.lastName} />
        </label>
        <label className="form-wide">
          <span>E-mailová adresa</span>
          <input maxLength={254} onChange={(event) => update({ email: event.target.value })} required type="email" value={form.email} />
        </label>
        <label>
          <span>Datum narození</span>
          <input max={localDateString(new Date())} onChange={(event) => update({ birthDate: event.target.value })} required type="date" value={form.birthDate} />
        </label>
        <label>
          <span>Pohlaví</span>
          <select onChange={(event) => update({ gender: event.target.value as ProfileGender })} required value={form.gender}>
            <option disabled value="">Vyber pohlaví</option>
            <option value="MALE">Muž</option>
            <option value="FEMALE">Žena</option>
            <option value="OTHER">Jiné</option>
          </select>
        </label>
        <label>
          <span>Výška</span>
          <div className="unit-input"><input max="250" min="100" onChange={(event) => update({ heightCm: event.target.value })} required type="number" value={form.heightCm} /><small>cm</small></div>
        </label>
        <label>
          <span>Aktuální hmotnost</span>
          <div className="unit-input"><input max="300" min="30" onChange={(event) => update({ weightKg: event.target.value })} required step="0.1" type="number" value={form.weightKg} /><small>kg</small></div>
        </label>
      </div>
      <div className="settings-actions">
        <Button className="accent-button" disabled={saving} type="submit">{saving ? "Ukládám…" : "Uložit osobní údaje"}</Button>
      </div>
      <p className="mt-3 text-sm text-slate-600" role="status">{message}</p>
    </form>
  );
}
