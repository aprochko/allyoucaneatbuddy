import { useState, type FormEvent } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "../api/client";
import { Link } from "react-router";
import { useAiSettings, useAiStatus, useIssueMcpToken, useMcpTokens, useMe, useRevokeMcpToken, useSetAiModel } from "../api/hooks";
import { Icon } from "../components/Icon";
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
        <Link to="/dishes" className="glass rise press flex items-center gap-3 rounded-3xl p-4">
          <span className="grid size-11 shrink-0 place-items-center rounded-2xl text-accent" style={{ background: "var(--accent-soft)" }}>
            <Icon name="bowl" size={22} />
          </span>
          <span className="min-w-0 flex-1">
            <span className="block text-[15px] font-extrabold">{t("settings.dishes")}</span>
            <span className="block text-[13px] font-medium text-ink-2">{t("settings.dishesHint")}</span>
          </span>
          <Icon name="right" size={20} className="text-ink-3" />
        </Link>
        <AiModelCard />
        <AssistantsCard />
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

const MODEL_NAMES: Record<string, string> = {
  "claude-sonnet-5-5": "Sonnet 5.5",
  "claude-opus-5-5": "Opus 5.5",
  "claude-haiku-5-5": "Haiku 5.5",
};

/** For admins: which Claude model recognizes food, reviews weeks and answers in the chat. */
/** Tokens for assistants (ps:link, Claude): the address with the token is shown once, when made. */
function AssistantsCard() {
  const { data: list } = useMcpTokens();
  const issue = useIssueMcpToken();
  const revoke = useRevokeMcpToken();
  const [label, setLabel] = useState("");
  const [made, setMade] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const make = async () => {
    const r = await issue.mutateAsync(label.trim() || t("mcp.defaultLabel"));
    setMade(`${location.origin}${r.path}`);
    setCopied(false);
    setLabel("");
  };
  return (
    <Card className="space-y-3">
      <div>
        <h2 className="text-lg font-bold">{t("mcp.title")}</h2>
        <p className="text-[13px] font-medium text-ink-2">{t("mcp.hint")}</p>
      </div>
      {made && (
        <div className="space-y-2 rounded-2xl bg-accent/10 p-3">
          <p className="text-[13px] font-semibold text-ink-2">{t("mcp.once")}</p>
          <code className="block break-all rounded-xl bg-surface p-2 text-xs">{made}</code>
          <button
            className="btn w-full"
            onClick={async () => {
              await navigator.clipboard?.writeText(made);
              setCopied(true);
            }}
          >
            {copied ? t("mcp.copied") : t("mcp.copy")}
          </button>
        </div>
      )}
      {(list ?? []).length > 0 && (
        <ul className="divide-y divide-line">
          {list!.map((k) => (
            <li key={k.id} className="flex items-center justify-between gap-3 py-2.5">
              <span className="min-w-0">
                <span className="block truncate font-semibold">{k.label}</span>
                <span className="block text-xs text-ink-3">
                  {k.lastUsedAt ? t("mcp.used", { when: new Date(k.lastUsedAt).toLocaleString("ru", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" }) }) : t("mcp.unused")}
                </span>
              </span>
              <button
                className="shrink-0 rounded-full bg-danger/10 px-3 py-1.5 text-sm font-semibold text-danger"
                disabled={revoke.isPending}
                onClick={() => confirm(t("mcp.revokeAsk", { name: k.label })) && revoke.mutate(k.id)}
              >
                {t("mcp.revoke")}
              </button>
            </li>
          ))}
        </ul>
      )}
      <div className="flex gap-2">
        <input className="field flex-1" placeholder={t("mcp.labelHint")} value={label} maxLength={80} onChange={(e) => setLabel(e.target.value)} />
        <button className="btn shrink-0" onClick={make} disabled={issue.isPending}>
          {t("mcp.add")}
        </button>
      </div>
    </Card>
  );
}

function AiModelCard() {
  const { data: me } = useMe();
  const { data: ai } = useAiStatus();
  const admin = me?.role === "ADMIN" && !!ai?.enabled;
  const { data: s } = useAiSettings(admin);
  const set = useSetAiModel();
  if (!admin || !s) return null;
  return (
    <Card className="space-y-3">
      <div>
        <h2 className="text-lg font-bold">{t("settings.aiModel")}</h2>
        <p className="text-[13px] font-medium text-ink-2">{t("settings.aiModelHint")}</p>
      </div>
      <div className="grid grid-cols-3 gap-1 rounded-full bg-surface-3 p-1" role="radiogroup">
        {s.choices.map((m) => (
          <button
            key={m}
            role="radio"
            aria-checked={s.model === m}
            disabled={set.isPending}
            onClick={() => set.mutate(m)}
            className={`rounded-full py-2 text-sm font-bold transition ${s.model === m ? "bg-surface text-ink shadow-sm" : "text-ink-2"}`}
          >
            {MODEL_NAMES[m] ?? m}
          </button>
        ))}
      </div>
      <p className="text-xs font-semibold text-ink-3">
        {t(`settings.aiModel.${s.model.includes("opus") ? "opus" : s.model.includes("haiku") ? "haiku" : "sonnet"}` as MessageKey)}
        {s.chosen && s.model !== s.configured && (
          <>
            {" · "}
            <button className="font-bold text-accent" onClick={() => set.mutate(null)}>
              {t("settings.aiModelReset", { name: MODEL_NAMES[s.configured] ?? s.configured })}
            </button>
          </>
        )}
      </p>
    </Card>
  );
}
