import { useState, type FormEvent } from "react";
import { ApiError, login, register, type AuthSession } from "./api";
import { Icon } from "./ui";

export default function AuthScreen({
  onAuthenticated,
}: {
  onAuthenticated: (session: AuthSession) => void;
}) {
  const [isRegistering, setIsRegistering] = useState(false);
  const [firstName, setFirstName] = useState("");
  const [lastName, setLastName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [isSubmitting, setIsSubmitting] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    setIsSubmitting(true);
    try {
      const session = isRegistering
        ? await register(firstName, lastName, email, password)
        : await login(email, password);
      onAuthenticated(session);
    } catch (cause) {
      setError(
        cause instanceof ApiError
          ? cause.message
          : "Přihlášení se nepodařilo.",
      );
    } finally {
      setIsSubmitting(false);
    }
  }

  return (
    <main className="grid min-h-screen place-items-center bg-[#f7f6f3] px-4 py-10 text-[#1c1b20]">
      <section className="w-full max-w-md rounded-2xl border border-[#ebe8ec] bg-white p-8 shadow-[0_12px_42px_#27202d12]">
        <div className="mb-8 flex items-center gap-3">
          <span className="grid h-10 w-10 place-items-center rounded-xl bg-[#8c5cf6] text-white shadow-[0_6px_18px_#8c5cf645]">
            <Icon name="activity" size={22} />
          </span>
          <span className="font-[Manrope] text-xl font-bold">FitPlanner</span>
        </div>
        <span className="text-[10px] font-extrabold tracking-[1.4px] text-[#8c5cf6]">
          TRÉNINK A JÍDELNÍČEK
        </span>
        <h1 className="mt-2 text-2xl font-extrabold">
          {isRegistering ? "Vytvoř si účet" : "Vítej zpět"}
        </h1>
        <p className="mt-2 text-sm text-[#77737d]">
          Přihlas se a měj svůj plán, jídelníček a pokrok bezpečně uložené.
        </p>

        <form className="mt-7 grid gap-4" onSubmit={submit}>
          {isRegistering && (
            <div className="grid grid-cols-2 gap-3">
              <label className="grid gap-1.5 text-xs font-semibold">
                Jméno
                <input
                  autoComplete="given-name"
                  className="min-h-11 rounded-lg border border-[#ded9e1] px-3 text-sm font-normal outline-none focus:border-[#9e78ee]"
                  maxLength={100}
                  onChange={(event) => setFirstName(event.target.value)}
                  required
                  value={firstName}
                />
              </label>
              <label className="grid gap-1.5 text-xs font-semibold">
                Příjmení
                <input
                  autoComplete="family-name"
                  className="min-h-11 rounded-lg border border-[#ded9e1] px-3 text-sm font-normal outline-none focus:border-[#9e78ee]"
                  maxLength={100}
                  onChange={(event) => setLastName(event.target.value)}
                  required
                  value={lastName}
                />
              </label>
            </div>
          )}
          <label className="grid gap-1.5 text-xs font-semibold">
            E-mail
            <input
              autoComplete="email"
              className="min-h-11 rounded-lg border border-[#ded9e1] px-3 text-sm font-normal outline-none focus:border-[#9e78ee]"
              onChange={(event) => setEmail(event.target.value)}
              required
              type="email"
              value={email}
            />
          </label>
          <label className="grid gap-1.5 text-xs font-semibold">
            Heslo
            <input
              autoComplete={isRegistering ? "new-password" : "current-password"}
              className="min-h-11 rounded-lg border border-[#ded9e1] px-3 text-sm font-normal outline-none focus:border-[#9e78ee]"
              minLength={isRegistering ? 8 : undefined}
              onChange={(event) => setPassword(event.target.value)}
              required
              type="password"
              value={password}
            />
            {isRegistering && (
              <small className="font-normal text-[#89858e]">Nejméně 8 znaků.</small>
            )}
          </label>
          {error && (
            <p className="rounded-lg bg-[#fff0ef] px-3 py-2 text-sm text-[#a43830]" role="alert">
              {error}
            </p>
          )}
          <button
            className="mt-1 min-h-11 rounded-lg bg-[#8c5cf6] px-4 text-sm font-bold text-white transition hover:bg-[#7545dc] disabled:cursor-wait disabled:opacity-60"
            disabled={isSubmitting}
            type="submit"
          >
            {isSubmitting
              ? "Odesílám…"
              : isRegistering
                ? "Vytvořit účet"
                : "Přihlásit se"}
          </button>
        </form>

        <p className="mt-6 text-center text-sm text-[#77737d]">
          {isRegistering ? "Už máš účet?" : "Ještě nemáš účet?"}{" "}
          <button
            className="font-bold text-[#7953c9] hover:underline"
            onClick={() => {
              setIsRegistering((current) => !current);
              setError("");
            }}
            type="button"
          >
            {isRegistering ? "Přihlásit se" : "Zaregistrovat se"}
          </button>
        </p>
      </section>
    </main>
  );
}
