import { useState, type FormEvent } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "../api/client";
import type { Me } from "../api/types";
import { t } from "../i18n";
import type { MessageKey } from "../i18n/ru";

export function Login() {
  const qc = useQueryClient();
  const [login, setLogin] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const s = await api<{ user: Me }>("/api/auth/login", { body: { login, password, device: navigator.userAgent.slice(0, 120) } });
      qc.setQueryData(["me"], s.user);
    } catch (err) {
      const code = err instanceof ApiError ? err.code : "generic";
      setError(t((`error.${code}` in errorKeys ? `error.${code}` : "error.generic") as MessageKey));
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="grid min-h-dvh place-items-center px-6">
      <form onSubmit={submit} className="glass rise w-full max-w-sm rounded-[32px] p-7">
        <img src="/icon.svg" alt="" className="mx-auto mb-4 h-20 w-20 drop-shadow-xl" />
        <h1 className="mb-1 text-center text-2xl font-extrabold">{t("app.name")}</h1>
        <p className="mb-6 text-center text-muted">{t("login.title")}</p>
        <label className="mb-3 block">
          <span className="mb-1 block text-sm font-semibold">{t("login.login")}</span>
          <input className="field" autoComplete="username" value={login} onChange={(e) => setLogin(e.target.value)} required />
        </label>
        <label className="mb-5 block">
          <span className="mb-1 block text-sm font-semibold">{t("login.password")}</span>
          <input className="field" type="password" autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} required />
        </label>
        {error && <p className="mb-4 text-center text-sm font-semibold text-danger">{error}</p>}
        <button className="btn w-full" disabled={busy}>
          {t("login.submit")}
        </button>
      </form>
    </main>
  );
}

const errorKeys = { "error.bad_credentials": 1, "error.too_many_attempts": 1 } as const;
