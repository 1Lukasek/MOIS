import type { AiProposedAction } from "./api";
import { Button, Icon } from "./ui";

/** What became of a proposal: it stays pending until the user decides, a newer one replaces it. */
export type AiProposalState = "pending" | "applying" | "applied" | "rejected" | "superseded" | "failed";

/** What the model is told about a proposal, so it knows what the user did with its suggestion. */
export const proposalStateNotes: Record<AiProposalState, string> = {
  pending: "čeká na potvrzení",
  applying: "uživatel potvrdil, provádí se",
  applied: "uživatel potvrdil, změny provedeny",
  rejected: "uživatel zamítl, nic se nezměnilo",
  superseded: "nahrazeno novým návrhem, nic se nezměnilo",
  failed: "potvrzeno, ale nepodařilo se provést, nic se nezměnilo",
};

/** The changes the assistant suggests with the buttons to confirm or reject them. Nothing is changed before that. */
export default function AiProposalCard({ proposal, state, error, onConfirm, onReject }: {
  proposal: AiProposedAction[];
  state: AiProposalState;
  error?: string;
  onConfirm: () => void;
  onReject: () => void;
}) {
  return (
    <div className="ai-proposal" role="group" aria-label="Návrh změn od asistenta">
      <strong>{proposal.length === 1 ? "Navržená změna" : "Navržené změny"}</strong>
      <ul>
        {proposal.map((item, index) => <li key={index}>{item.summary}</li>)}
      </ul>
      {state === "pending" && (
        <div className="ai-proposal-actions">
          <Button className="ai-confirm" onClick={onConfirm}><Icon name="check" size={14} /> Potvrdit</Button>
          <Button className="outline-small" onClick={onReject}>Zamítnout</Button>
        </div>
      )}
      {state === "applying" && <small className="ai-proposal-state" role="status">Provádím změny…</small>}
      {state === "applied" && <small className="ai-proposal-state ok" role="status">Hotovo, změny jsou provedené.</small>}
      {state === "rejected" && <small className="ai-proposal-state">Zamítnuto, nic se nezměnilo.</small>}
      {state === "superseded" && <small className="ai-proposal-state">Nahrazeno novějším návrhem, nic se nezměnilo.</small>}
      {state === "failed" && (
        <small className="ai-proposal-state fail" role="alert">
          Změny se nepodařilo provést, nic se nezměnilo.{error ? ` ${error}` : ""}
        </small>
      )}
    </div>
  );
}
