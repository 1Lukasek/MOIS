import { useState, type FormEvent } from "react";
import { ApiError, changePassword, deleteAccount, type AuthSession } from "./api";
import { Button } from "./ui";

/** Password change and account deletion. Each asks for the current password. */
export default function AccountSettings({
  token,
  onSessionChanged,
  onSignedOut,
}: {
  token: string;
  onSessionChanged: (session: AuthSession) => void;
  onSignedOut: () => void;
}) {
  const [current, setCurrent] = useState("");
  const [next, setNext] = useState("");
  const [repeated, setRepeated] = useState("");
  const [passwordMessage, setPasswordMessage] = useState("");
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const [deletePassword, setDeletePassword] = useState("");
  const [deleteMessage, setDeleteMessage] = useState("");
  const [busy, setBusy] = useState(false);

  async function run(action: () => Promise<void>, show: (message: string) => void, fallback: string) {
    setBusy(true);
    show("");
    try {
      await action();
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 401) {
        onSignedOut();
        return;
      }
      show(cause instanceof Error ? cause.message : fallback);
    } finally {
      setBusy(false);
    }
  }

  function savePassword(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (next !== repeated) {
      setPasswordMessage("Nová hesla se neshodují.");
      return;
    }
    void run(async () => {
      onSessionChanged(await changePassword(token, current, next));
      setCurrent("");
      setNext("");
      setRepeated("");
      setPasswordMessage("Heslo je změněné. Na ostatních zařízeních je potřeba se přihlásit znovu.");
    }, setPasswordMessage, "Heslo se nepodařilo změnit.");
  }

  function removeAccount(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    void run(async () => {
      await deleteAccount(token, deletePassword);
      onSignedOut();
    }, setDeleteMessage, "Účet se nepodařilo smazat.");
  }

  return (
    <>
      <form className="panel settings-panel" onSubmit={savePassword}>
        <div className="settings-heading"><h2>Změna hesla</h2><p>Nové heslo musí mít 8 až 64 znaků.</p></div>
        <div className="form-grid">
          <label className="form-wide">
            <span>Současné heslo</span>
            <input autoComplete="current-password" onChange={(event) => { setCurrent(event.target.value); setPasswordMessage(""); }} required type="password" value={current} />
          </label>
          <label>
            <span>Nové heslo</span>
            <input autoComplete="new-password" maxLength={64} minLength={8} onChange={(event) => { setNext(event.target.value); setPasswordMessage(""); }} required type="password" value={next} />
          </label>
          <label>
            <span>Nové heslo znovu</span>
            <input autoComplete="new-password" maxLength={64} onChange={(event) => { setRepeated(event.target.value); setPasswordMessage(""); }} required type="password" value={repeated} />
          </label>
        </div>
        <div className="mt-6 flex flex-wrap items-center gap-3">
          <Button className="accent-button" disabled={busy} type="submit">Změnit heslo</Button>
          <p className="text-sm text-slate-600" role="status">{passwordMessage}</p>
        </div>
      </form>

      <form className="panel settings-panel mt-4" onSubmit={removeAccount}>
        <div className="settings-heading">
          <h2>Smazání účtu</h2>
          <p>Smaže se jméno, e-mail a heslo a už se nepůjde přihlásit. Záznamy o trénincích, jídle a váze zůstanou uložené bez jména a e-mailu. Nejde to vrátit.</p>
        </div>
        {confirmingDelete ? (
          <>
            <div className="form-grid">
              <label className="form-wide">
                <span>Pro potvrzení zadej heslo</span>
                <input autoComplete="current-password" autoFocus onChange={(event) => { setDeletePassword(event.target.value); setDeleteMessage(""); }} required type="password" value={deletePassword} />
              </label>
            </div>
            <div className="mt-6 flex flex-wrap items-center gap-3">
              <Button className="accent-button danger-solid" disabled={busy} type="submit">Ano, smazat účet</Button>
              <Button className="outline-small" disabled={busy} onClick={() => { setConfirmingDelete(false); setDeletePassword(""); setDeleteMessage(""); }}>Zrušit</Button>
              <p className="text-sm text-slate-600" role="status">{deleteMessage}</p>
            </div>
          </>
        ) : (
          <div className="mt-6">
            <Button className="outline-small danger" onClick={() => setConfirmingDelete(true)}>Smazat účet</Button>
          </div>
        )}
      </form>
    </>
  );
}
