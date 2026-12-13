import { useEffect, useState, type FormEvent } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "../api/client";
import { Link } from "react-router";
import { useAiSettings, useAiStatus, useAdminIssueMcpToken, useAdminMcpTokens, useAdminRevokeMcpToken, useAdminUsers, useAiUsage, useCreateFamily, useDeleteFamily, useFamilies, useIssueMcpToken, useMcpScope, useMcpTokens, useMe, useSetMcpScope,
  useSetShowFamily, useRevokeMcpToken, useSetAiModel, type McpToken } from "../api/hooks";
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
        <Link to="/family" className="glass rise press flex items-center gap-3 rounded-3xl p-4">
          <span className="grid size-11 shrink-0 place-items-center rounded-2xl text-accent" style={{ background: "var(--accent-soft)" }}>
            <Icon name="family" size={22} />
          </span>
          <span className="min-w-0 flex-1">
            <span className="block text-[15px] font-extrabold">{t("settings.family")}</span>
            <span className="block text-[13px] font-medium text-ink-2">{t("settings.familyHint")}</span>
          </span>
          <Icon name="right" size={20} className="text-ink-3" />
        </Link>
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
        <AndroidCard />
        <FamiliesCard />
        <AiModelCard />
        <AiUsageCard />
        <AssistantsCard />
        <HeaderCard />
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
/** For the server's owner: families kept apart on this server, each started with its parent. */
function FamiliesCard() {
  const { data: me } = useMe();
  const owner = !!me?.owner;
  const { data: list } = useFamilies(owner);
  const create = useCreateFamily();
  const remove = useDeleteFamily();
  const [open, setOpen] = useState(false);
  const [f, setF] = useState({ name: "", adminName: "", login: "", password: "" });
  const [err, setErr] = useState<string | null>(null);
  if (!owner) return null;
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setErr(null);
    try {
      await create.mutateAsync({ ...f, name: f.name.trim(), adminName: f.adminName.trim(), login: f.login.trim() });
      setF({ name: "", adminName: "", login: "", password: "" });
      setOpen(false);
    } catch (x) {
      setErr(x instanceof ApiError && x.code === "login_taken" ? t("families.loginTaken") : t("families.failed"));
    }
  };
  return (
    <Card className="space-y-3">
      <div>
        <h2 className="text-lg font-bold">{t("families.title")}</h2>
        <p className="text-[13px] font-medium text-ink-2">{t("families.hint")}</p>
      </div>
      <ul className="divide-y divide-line">
        {(list ?? []).map((x) => (
          <li key={x.id} className="flex items-center justify-between gap-3 py-2.5">
            <span className="min-w-0">
              <span className="block truncate font-semibold">
                {x.name}
                {x.id === me?.familyId && <span className="font-medium text-ink-2"> · {t("families.yours")}</span>}
              </span>
              <span className="block text-xs text-ink-3">{t("families.counts", { people: x.people, profiles: x.profiles })}</span>
            </span>
            {x.id !== me?.familyId && (
              <button
                className="shrink-0 rounded-full bg-danger/10 px-3 py-1.5 text-sm font-semibold text-danger"
                disabled={remove.isPending}
                onClick={() => confirm(t("families.deleteAsk", { name: x.name })) && remove.mutate(x.id)}
              >
                {t("families.delete")}
              </button>
            )}
          </li>
        ))}
      </ul>
      {open ? (
        <form onSubmit={submit} className="space-y-2">
          <input className="field w-full" required maxLength={60} placeholder={t("families.name")} value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} />
          <input className="field w-full" required maxLength={60} placeholder={t("families.adminName")} value={f.adminName} onChange={(e) => setF({ ...f, adminName: e.target.value })} />
          <input className="field w-full" required pattern="[a-zA-Z0-9._\-]{2,32}" autoComplete="off" placeholder={t("families.login")} value={f.login} onChange={(e) => setF({ ...f, login: e.target.value })} />
          <input className="field w-full" required minLength={8} type="password" autoComplete="new-password" placeholder={t("families.password")} value={f.password} onChange={(e) => setF({ ...f, password: e.target.value })} />
          {err && <p className="text-sm font-semibold text-danger">{err}</p>}
          <button className="btn w-full" disabled={create.isPending}>{t("families.create")}</button>
        </form>
      ) : (
        <button className="btn w-full" onClick={() => setOpen(true)}>{t("families.add")}</button>
      )}
    </Card>
  );
}

/** For a parent: the whole family in the header chips, or only their own diary. */
function HeaderCard() {
  const { data: me } = useMe();
  const set = useSetShowFamily();
  if (me?.role !== "ADMIN") return null;
  const family = set.isPending ? set.variables : me.showFamily;
  return (
    <Card className="space-y-1.5">
      <h2 className="text-lg font-bold">{t("settings.header")}</h2>
      <Segmented<"family" | "own"> value={family ? "family" : "own"} options={["family", "own"]} label={(x) => t(`settings.header.${x}` as MessageKey)} onChange={(x) => set.mutate(x === "family")} />
      <p className="text-xs text-ink-3">{t(family ? "settings.headerHint.family" : "settings.headerHint.own")}</p>
    </Card>
  );
}

/** Tokens for assistants (ps:link, Claude): the address with the token is shown once, when made. */
function AssistantsCard() {
  const { data: me } = useMe();
  const admin = me?.role === "ADMIN";
  const own = useMcpTokens();
  const all = useAdminMcpTokens(admin);
  const { data: people } = useAdminUsers(admin);
  const list: (McpToken & { userName?: string })[] | undefined = admin ? all.data : own.data;
  const issueOwn = useIssueMcpToken();
  const issueFor = useAdminIssueMcpToken();
  const revokeOwn = useRevokeMcpToken();
  const revokeAny = useAdminRevokeMcpToken();
  const issue = admin ? issueFor : issueOwn;
  const revoke = admin ? revokeAny : revokeOwn;
  const scope = useMcpScope();
  const setScope = useSetMcpScope();
  const family = setScope.isPending ? setScope.variables : (scope.data?.family ?? false);
  const [who, setWho] = useState("");
  const forId = who || me?.id || "";
  const [label, setLabel] = useState("");
  const [made, setMade] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const make = async () => {
    const name = label.trim() || t("mcp.defaultLabel");
    const r = admin ? await issueFor.mutateAsync({ userId: forId, label: name }) : await issueOwn.mutateAsync(name);
    setMade(`${location.origin}${r.path}`);
    setCopied(false);
    setLabel("");
  };
  return (
    <Card className="space-y-3">
      <div>
        <h2 className="text-lg font-bold">{t("mcp.title")}</h2>
        <p className="text-[13px] font-medium text-ink-2">{t(admin ? "mcp.adminHint" : "mcp.hint")}</p>
      </div>
      <div className="space-y-1.5">
        <p className="text-[13px] font-semibold text-ink-2">{t("mcp.scope")}</p>
        <Segmented<"own" | "family"> value={family ? "family" : "own"} options={["own", "family"]} label={(x) => t(`mcp.scope.${x}` as MessageKey)} onChange={(x) => setScope.mutate(x === "family")} />
        <p className="text-xs text-ink-3">{t(family ? "mcp.scopeHint.family" : "mcp.scopeHint.own")}</p>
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
                <span className="block truncate font-semibold">
                  {k.label}
                  {admin && k.userName && <span className="font-medium text-ink-2"> · {k.userName}</span>}
                </span>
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
      {admin && (people ?? []).length > 1 && (
        <select className="field w-full" aria-label={t("mcp.forWhom")} value={forId} onChange={(e) => setWho(e.target.value)}>
          {people!.map((u) => (
            <option key={u.id} value={u.id}>
              {t("mcp.forWhomOption", { name: u.name })}
            </option>
          ))}
        </select>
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

const tokens = (n: number) => (n >= 1_000_000 ? `${(n / 1_000_000).toFixed(1).replace(".", ",")} млн` : n >= 1000 ? `${Math.round(n / 1000)} тыс.` : String(n));
const usd = (v: number) => `≈ $${v < 10 ? v.toFixed(2) : Math.round(v)}`;

/** The Android app from this server (/nyam.apk, built with every release); hidden when the build has none. */
function AndroidCard() {
  const [apk, setApk] = useState<{ version: string; bytes: number } | null>(null);
  useEffect(() => {
    fetch("/nyam-apk.json", { cache: "no-store" })
      .then((r) => (r.ok && r.headers.get("content-type")?.includes("json") ? r.json() : null))
      .then(setApk)
      .catch(() => setApk(null));
  }, []);
  if (!apk) return null;
  return (
    <Card className="flex items-center gap-3">
      <span className="grid size-11 shrink-0 place-items-center rounded-2xl bg-accent/10 text-accent">
        <Icon name="download" size={22} />
      </span>
      <div className="min-w-0 flex-1">
        <div className="font-bold">{t("android.title")}</div>
        <div className="text-[13px] font-medium text-ink-2">{t("android.hint", { version: apk.version, mb: (apk.bytes / 1048576).toFixed(1).replace(".", ",") })}</div>
      </div>
      <a className="btn shrink-0 !px-4" href="/nyam.apk" download={`nyam-${apk.version}.apk`}>
        {t("android.get")}
      </a>
    </Card>
  );
}

/** For the admin: what the AI was used for and what it cost, per person; requests Claude found off topic. */
function AiUsageCard() {
  const { data: me } = useMe();
  const admin = !!me?.owner;
  const [days, setDays] = useState(30);
  const { data: r } = useAiUsage(admin, days);
  if (!admin || !r) return null;
  return (
    <Card className="space-y-3">
      <div className="flex items-start gap-3">
        <div className="flex-1">
          <h2 className="text-lg font-bold">{t("usage.title")}</h2>
          <p className="text-[13px] font-medium text-ink-2">{t("usage.hint")}</p>
        </div>
        <div className="grid shrink-0 grid-cols-2 gap-1 rounded-full bg-surface-3 p-1">
          {[7, 30].map((d) => (
            <button key={d} onClick={() => setDays(d)} className={`rounded-full px-3 py-1.5 text-sm font-bold ${days === d ? "bg-surface text-ink shadow-sm" : "text-ink-2"}`}>
              {t("usage.days", { n: d })}
            </button>
          ))}
        </div>
      </div>
      <div className="grid grid-cols-4 gap-2 text-center">
        {[
          [String(r.requests), t("usage.requests")],
          [tokens(r.inputTokens + r.outputTokens), t("usage.tokens")],
          [usd(r.costUsd), t("usage.cost")],
          [String(r.offTopic), t("usage.offTopic")],
        ].map(([v, l], i) => (
          <div key={l} className="rounded-2xl bg-surface-2 px-1 py-2">
            <div className="text-[17px] font-extrabold" style={i === 3 && r.offTopic > 0 ? { color: "var(--warn)" } : undefined}>{v}</div>
            <div className="text-[11px] font-semibold text-ink-3">{l}</div>
          </div>
        ))}
      </div>
      {r.rows.length === 0 ? (
        <p className="text-[13px] font-medium text-ink-3">{t("usage.none")}</p>
      ) : (
        <div className="divide-y divide-line">
          {r.rows.map((x) => (
            <div key={x.userId + x.feature} className="flex items-center gap-3 py-2">
              <div className="min-w-0 flex-1">
                <div className="truncate text-sm font-bold">{x.name ?? t("usage.server")}</div>
                <div className="text-xs font-medium text-ink-2">
                  {featureName(x.feature)}
                  {" · "}
                  {t("usage.row", { n: x.requests, tokens: tokens(x.inputTokens + x.outputTokens) })}
                </div>
              </div>
              {x.offTopic > 0 && (
                <span className="shrink-0 rounded-full px-2 py-0.5 text-xs font-bold" style={{ background: "color-mix(in oklab, var(--warn) 14%, transparent)", color: "var(--warn)" }}>
                  {t("usage.offTopicN", { n: x.offTopic })}
                </span>
              )}
              <div className="shrink-0 text-sm font-bold tabular-nums">{usd(x.costUsd)}</div>
            </div>
          ))}
        </div>
      )}
    </Card>
  );
}

function featureName(f: string): string {
  const key = `usage.f.${f}` as MessageKey;
  return t(key) === key ? f : t(key);
}

function AiModelCard() {
  const { data: me } = useMe();
  const { data: ai } = useAiStatus();
  const admin = !!me?.owner && !!ai?.enabled;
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
