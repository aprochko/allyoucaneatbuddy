import { useState, type FormEvent } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "../api/client";
import { Card, Screen } from "../components/Screen";
import { t } from "../i18n";
import type { MessageKey } from "../i18n/ru";
import { PALETTES, readLook, saveLook, type Look, type Mode } from "../lib/theme";
import { Segmented } from "./Family";

export function Settings() {
  const qc = useQueryClient();
  const [look, setLook] = useState<Look>(readLook);
  const change = (next: Partial<Look>) => {
    const l = { ...look, ...next };
    setLook(l);
    saveLook(l);
  };

  return (
    <Screen title={t("settings.title")}>
      <div className="space-y-4">
        <Card className="space-y-4">
          <h2 className="text-lg font-bold">{t("settings.look")}</h2>
          <div className="grid grid-cols-3 gap-3">
            {PALETTES.map((p) => (
              <button
                key={p}
                onClick={() => change({ palette: p })}
                data-theme={p}
                className={`relative overflow-hidden rounded-2xl p-3 text-left text-sm font-semibold ${look.palette === p ? "ring-2 ring-accent" : ""}`}
                style={{ background: "var(--bg)", color: "#0f1a17" }}
              >
                <span
                  className="absolute inset-0 opacity-90"
                  style={{ background: "radial-gradient(70% 80% at 20% 10%, var(--b1), transparent), radial-gradient(60% 70% at 90% 90%, var(--b2), transparent)" }}
                />
                <span className="relative mb-6 block h-5 w-5 rounded-full" style={{ background: "var(--accent)" }} />
                <span className="relative">{t(`palette.${p}` as MessageKey)}</span>
              </button>
            ))}
          </div>
          <Segmented<Mode> value={look.mode} options={["system", "light", "dark"]} label={(m) => t(`settings.mode.${m}` as MessageKey)} onChange={(m) => change({ mode: m })} />
          <label className="flex items-center justify-between gap-3">
            <span>
              <span className="block font-semibold">{t("settings.glass")}</span>
              <span className="text-sm text-muted">{t("settings.glassHint")}</span>
            </span>
            <input type="checkbox" className="h-6 w-6 accent-[var(--accent)]" checked={look.glass} onChange={(e) => change({ glass: e.target.checked })} />
          </label>
        </Card>

        <PasswordCard />

        <button
          className="btn btn-ghost w-full"
          onClick={async () => {
            await api("/api/auth/logout", { method: "POST" });
            qc.setQueryData(["me"], null);
            qc.removeQueries({ predicate: (q) => q.queryKey[0] !== "me" });
          }}
        >
          {t("settings.logout")}
        </button>
      </div>
    </Screen>
  );
}

function PasswordCard() {
  const [current, setCurrent] = useState("");
  const [next, setNext] = useState("");
  const [msg, setMsg] = useState<string | null>(null);
  async function submit(e: FormEvent) {
    e.preventDefault();
    try {
      await api("/api/auth/password", { body: { current, next } });
      setMsg(t("settings.passwordChanged"));
      setCurrent("");
      setNext("");
    } catch (err) {
      setMsg(t(err instanceof ApiError && err.code === "bad_password" ? "error.bad_password" : "error.generic"));
    }
  }
  return (
    <Card>
      <form onSubmit={submit} className="space-y-3">
        <h2 className="text-lg font-bold">{t("settings.password")}</h2>
        <input className="field" type="password" autoComplete="current-password" placeholder={t("settings.currentPassword")} value={current} onChange={(e) => setCurrent(e.target.value)} required />
        <input className="field" type="password" autoComplete="new-password" minLength={8} placeholder={t("settings.newPassword")} value={next} onChange={(e) => setNext(e.target.value)} required />
        {msg && <p className="text-sm font-semibold">{msg}</p>}
        <button className="btn w-full">{t("settings.password")}</button>
      </form>
    </Card>
  );
}
