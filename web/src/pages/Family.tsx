import { useState, type FormEvent, type ReactNode } from "react";
import { Link, useNavigate, useParams } from "react-router";
import { ApiError } from "../api/client";
import { usePrefs, useSetPrefs, useDeleteProfile, useFamilyOverview, useGoals, useMe, useProfiles, useRemoveAccess, useSaveGoal, useSaveProfile, useSetAccess, useTargets } from "../api/hooks";
import { FOCUSES, type Focus, type Goal, type GoalInput, type GoalPeriod, type Pace, type Profile, type ProfileInput, type Sex, type TeenView } from "../api/types";
import { Icon } from "../components/Icon";
import { MealsEditor } from "../components/MealsEditor";
import { Avatar } from "../components/ProfileChips";
import { MiniRing } from "../components/Rings";
import { tipLook, tipText } from "../lib/tips";
import { Card, Screen } from "../components/Screen";
import { int, isoDay, num, t } from "../i18n";
import type { MessageKey } from "../i18n/ru";

const PALS = [1.4, 1.5, 1.6, 1.8, 2.0];
export const COLORS = ["#10b981", "#0ea5e9", "#8b5cf6", "#f43f5e", "#f59e0b", "#14b8a6", "#ec4899", "#64748b"];

/** The family: one card per person. A parent adds people; each card opens the person's screen. */
export function Family() {
  const { data: me } = useMe();
  const { data: profiles } = useProfiles();
  const parent = me?.role === "ADMIN";
  return (
    <Screen
      title={t("family.title")}
      action={
        parent && (
          <Link to="/family/new" className="press mb-1 grid size-10 place-items-center rounded-full text-accent" style={{ background: "var(--accent-soft)" }} aria-label={t("family.add")} title={t("family.add")}>
            <Icon name="plus" size={22} />
          </Link>
        )
      }
    >
      <Overview />
      <h2 className="mb-2 mt-6 px-1 text-[13px] font-bold uppercase tracking-wider text-ink-2">{t("family.title")}</h2>
      <p className="mb-3 px-1 text-sm text-muted">{t("family.lead")}</p>
      <div className="space-y-3">
        {(profiles ?? []).map((p) => (
          <MemberCard key={p.id} profile={p} />
        ))}
      </div>
    </Screen>
  );
}

function MemberCard({ profile: p }: { profile: Profile }) {
  const { data: g } = useTargets(p.id);
  const { data: goals } = useGoals(p.id);
  const goal = goals?.find((x) => x.current);
  return (
    <Link to={`/family/${p.id}`} className="block">
      <Card className="!p-4">
        <div className="flex items-center gap-3">
          <Avatar profile={p} size={48} />
          <div className="min-w-0 flex-1">
            <div className="flex flex-wrap items-center gap-x-2 text-lg font-bold">
              {p.name}
              {p.me && <Badge>{t("member.me")}</Badge>}
              {p.parent && !p.me && <Badge>{t("member.parent")}</Badge>}
            </div>
            <div className="text-sm text-muted">
              {t("family.age", { n: p.age })} · {num(p.heightCm)} см · {num(p.weightKg)} кг
            </div>
            {(goal || g) && (
              <div className="mt-1 text-sm font-semibold">
                {goal && goalLabel(goal.goal, p.teen)}
                {goal && g && " · "}
                {g && `${int(g.kcal)} ${t("n.kcal")}`}
              </div>
            )}
          </div>
          <Icon name="right" className="text-muted" />
        </div>
      </Card>
    </Link>
  );
}

function Badge({ children }: { children: ReactNode }) {
  return <span className="rounded-full bg-accent/15 px-2 py-0.5 text-xs font-semibold text-accent">{children}</span>;
}

export function goalLabel(goal: Goal, teen: boolean) {
  return t(teen && goal === "MAINTAIN" ? "goal.teen.MAINTAIN" : (`goal.${goal}` as MessageKey));
}

/** /family/new: a parent adds someone — body data, then the goal questionnaire. */
export function NewMember() {
  const save = useSaveProfile();
  const nav = useNavigate();
  const [body, setBody] = useState<ProfileInput | null>(null);
  return (
    <Screen title={t("family.add")} back="/family">
      {!body ? (
        <BodyForm initial={null} onSubmit={(b) => setBody(b)} submitLabel={t("welcome.next")} />
      ) : (
        <>
          <GoalForm
            female={body.sex === "FEMALE"}
            teen={ageOf(body.birthDate) < 18}
            title={t("goal.leadOther", { name: body.name })}
            initial={null}
            busy={save.isPending}
            onBack={() => setBody(null)}
            onSubmit={async (goal) => {
              const p = await save.mutateAsync({ input: { ...body, goal } });
              nav(`/family/${p.id}`, { replace: true });
            }}
          />
          <ErrorLine error={save.error} />
        </>
      )}
    </Screen>
  );
}

/** /family/:id — one person: goal and its history, body data, sign-in. */
export function Member() {
  const { id } = useParams();
  const { data: me } = useMe();
  const { data: profiles } = useProfiles();
  const p = profiles?.find((x) => x.id === id);
  const [mode, setMode] = useState<"view" | "goal" | "body">("view");
  const parent = me?.role === "ADMIN";
  if (!p) return <Screen title="" back="/family" />;

  if (mode === "goal") return <GoalEdit profile={p} onDone={() => setMode("view")} />;
  if (mode === "body") return <BodyEdit profile={p} parent={parent} onDone={() => setMode("view")} />;

  return (
    <Screen
      title={
        <span className="flex items-center gap-3">
          <Avatar profile={p} size={40} /> {p.name}
        </span>
      }
      back="/family"
    >
      <div className="space-y-4">
        <GoalHistory profile={p} onChange={p.editable ? () => setMode("goal") : undefined} />
        <BodyCard profile={p} onEdit={p.editable ? () => setMode("body") : undefined} />
        <MealsEditor profileId={p.id} editable={p.editable} />
        <PrefsCard profile={p} />
        {parent && <AccessCard profile={p} />}
        {parent && !p.me && <DeleteMember profile={p} />}
      </div>
    </Screen>
  );
}

function DeleteMember({ profile: p }: { profile: Profile }) {
  const del = useDeleteProfile();
  const nav = useNavigate();
  return (
    <div>
      <ErrorLine error={del.error} />
      <button
        type="button"
        disabled={del.isPending}
        className="w-full rounded-2xl border border-danger/40 py-3 text-sm font-semibold text-danger"
        onClick={async () => {
          if (confirm(t("profile.deleteAsk", { name: p.name }))) {
            await del.mutateAsync(p.id);
            nav("/family", { replace: true });
          }
        }}
      >
        {t("profile.delete")}
      </button>
    </div>
  );
}

function GoalHistory({ profile: p, onChange }: { profile: Profile; onChange?: () => void }) {
  const { data: periods } = useGoals(p.id);
  const { data: g } = useTargets(p.id);
  const current = periods?.find((x) => x.current);
  const past = (periods ?? []).filter((x) => !x.current);
  return (
    <>
      <Card>
        <div className="mb-1 text-sm font-semibold text-muted">{t("goal.current")}</div>
        {current && (
          <>
            <div className="text-xl font-bold">{goalLabel(current.goal, p.teen)}</div>
            <div className="text-sm text-muted">
              {t("goal.since", { date: dateLabel(current.startedOn) })}
              {current.goal !== "MAINTAIN" && ` · ${t(`pace.${current.pace}` as MessageKey)}`}
              {current.targetWeightKg != null && ` · ${num(current.targetWeightKg)} кг`}
            </div>
            {current.focus.length > 0 && (
              <div className="mt-2 flex flex-wrap gap-1.5">
                {current.focus.map((f) => (
                  <Badge key={f}>{t(`focus.${f}` as MessageKey)}</Badge>
                ))}
              </div>
            )}
          </>
        )}
        {g && (
          <div className="mt-3 grid grid-cols-4 gap-2 text-center text-sm">
            <Num value={int(g.kcal)} label={t("n.kcal")} />
            <Num value={int(g.proteinG)} label={`${t("n.protein")}, ${t("n.g")}`} />
            <Num value={int(g.fiberG)} label={`${t("n.fiber")}, ${t("n.g")}`} />
            <Num value={int(g.freeSugarMaxG)} label={`${t("n.sugar")} ≤`} />
          </div>
        )}
        {current && <PeriodStats period={current} />}
        {onChange && (
          <button onClick={onChange} className="btn btn-ghost mt-4 w-full">
            {t("goal.change")}
          </button>
        )}
      </Card>
      {past.length > 0 && (
        <Card>
          <h2 className="mb-2 text-lg font-bold">{t("goal.history")}</h2>
          <ul className="divide-y divide-line">
            {past.map((x) => (
              <li key={x.id} className="py-3">
                <div className="flex justify-between gap-2">
                  <b>{goalLabel(x.goal, p.teen)}</b>
                  <span className="text-sm text-muted">{t("goal.range", { from: dateLabel(x.startedOn), to: dateLabel(x.endedOn!) })}</span>
                </div>
                <PeriodStats period={x} />
              </li>
            ))}
          </ul>
        </Card>
      )}
    </>
  );
}

function PeriodStats({ period: x }: { period: GoalPeriod }) {
  return (
    <div className="mt-2 space-y-0.5 text-sm text-muted">
      <div>
        {t("goal.days", { n: x.days })} · {t("goal.logged", { n: x.loggedDays, total: x.days })}
      </div>
      {x.loggedDays > 0 ? (
        <>
          <div>{t("goal.avgKcal", { avg: int(x.avgKcal), target: int(x.targetKcal) })}</div>
          <div>
            {t("goal.avgProtein", { avg: int(x.avgProtein), target: int(x.targetProtein) })} · {t("goal.avgFiber", { avg: int(x.avgFiber), target: int(x.targetFiber) })}
          </div>
        </>
      ) : (
        <div>{t("goal.noLogs")}</div>
      )}
      {x.weightStart != null && x.weightEnd != null && <div>{t("goal.weight", { from: num(x.weightStart), to: num(x.weightEnd) })}</div>}
    </div>
  );
}

function Num({ value, label }: { value: string; label: string }) {
  return (
    <div className="rounded-2xl bg-accent/10 py-2">
      <div className="text-lg font-bold">{value}</div>
      <div className="text-[11px] leading-tight text-muted">{label}</div>
    </div>
  );
}

function GoalEdit({ profile: p, onDone }: { profile: Profile; onDone: () => void }) {
  const { data: periods } = useGoals(p.id);
  const save = useSaveGoal(p.id);
  const current = periods?.find((x) => x.current);
  return (
    <Screen title={p.name} onBack={onDone}>
      <GoalForm
        female={p.sex === "FEMALE"}
        teen={p.teen}
        title={p.me ? t("goal.title") : t("goal.leadOther", { name: p.name })}
        initial={current ? { goal: current.goal, pace: current.pace, targetWeightKg: current.targetWeightKg, focus: current.focus, note: current.note } : null}
        busy={save.isPending}
        onSubmit={async (g) => {
          await save.mutateAsync(g);
          onDone();
        }}
      />
      <ErrorLine error={save.error} />
    </Screen>
  );
}

/** The goal questionnaire: what, how fast, the weight wanted, what else matters. */
export function GoalForm({
  female,
  teen,
  title,
  initial,
  busy,
  onSubmit,
  onBack,
}: {
  /** false hides «breastfeeding» */
  female?: boolean;
  teen: boolean;
  title: string;
  initial: GoalInput | null;
  busy: boolean;
  onSubmit: (g: GoalInput) => void;
  onBack?: () => void;
}) {
  const [g, setG] = useState<GoalInput>(initial ?? { goal: "MAINTAIN", pace: "NORMAL", targetWeightKg: null, focus: [], note: null });
  const toggle = (f: Focus) => setG({ ...g, focus: g.focus.includes(f) ? g.focus.filter((x) => x !== f) : [...g.focus, f] });
  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        onSubmit(g);
      }}
      className="space-y-4"
    >
      <Card className="space-y-3">
        <h2 className="text-xl font-bold">{title}</h2>
        <p className="text-sm text-muted">{t("goal.lead")}</p>
        {(["LOSE", "MAINTAIN", "GAIN"] as Goal[]).map((x) => (
          <button
            type="button"
            key={x}
            onClick={() => setG({ ...g, goal: x })}
            className={`flex w-full items-center gap-3 rounded-2xl border-2 p-3 text-left transition ${g.goal === x ? "border-accent bg-accent/10" : "border-line"}`}
          >
            <span className={`grid h-6 w-6 shrink-0 place-items-center rounded-full border-2 ${g.goal === x ? "border-accent bg-accent text-accent-ink" : "border-line"}`}>
              {g.goal === x && <Icon name="check" size={14} />}
            </span>
            <span>
              <span className="block font-bold">{goalLabel(x, teen)}</span>
              <span className="block text-sm text-muted">{t(`goal.${x}.hint` as MessageKey)}</span>
            </span>
          </button>
        ))}
      </Card>

      {g.goal !== "MAINTAIN" && (
        <Card className="space-y-3">
          <h3 className="font-bold">{t("goal.pace")}</h3>
          <Segmented<Pace> value={g.pace} options={["SLOW", "NORMAL", "FAST"]} label={(x) => t(`pace.${x}` as MessageKey)} onChange={(x) => setG({ ...g, pace: x })} />
          <p className="text-sm text-muted">{t(`pace.${g.goal}.${g.pace}` as MessageKey)}</p>
          <label className="block">
            <span className="mb-1 block text-sm font-semibold">{t("goal.targetWeight")}</span>
            <input
              className="field"
              type="number"
              step="0.5"
              inputMode="decimal"
              value={g.targetWeightKg ?? ""}
              onChange={(e) => setG({ ...g, targetWeightKg: e.target.value === "" ? null : Number(e.target.value) })}
            />
          </label>
        </Card>
      )}

      <Card className="space-y-3">
        <h3 className="font-bold">{t("goal.focus")}</h3>
        <div className="flex flex-wrap gap-2">
          {FOCUSES.filter((f) => f !== "BREASTFEEDING" || (female !== false && !teen)).map((f) => (
            <button
              type="button"
              key={f}
              onClick={() => toggle(f)}
              className={`rounded-full px-4 py-2 text-sm font-semibold transition ${g.focus.includes(f) ? "bg-accent text-accent-ink" : "bg-accent/10 text-accent"}`}
            >
              {t(`focus.${f}` as MessageKey)}
            </button>
          ))}
        </div>
        <label className="block">
          <span className="mb-1 block text-sm font-semibold">{t("goal.note")}</span>
          <input className="field" value={g.note ?? ""} maxLength={500} onChange={(e) => setG({ ...g, note: e.target.value })} />
        </label>
      </Card>

      <div className="flex gap-3">
        {onBack && (
          <button type="button" className="btn btn-ghost flex-1" onClick={onBack}>
            {t("welcome.back")}
          </button>
        )}
        <button className="btn flex-[2]" disabled={busy}>
          {t("goal.save")}
        </button>
      </div>
    </form>
  );
}

function BodyCard({ profile: p, onEdit }: { profile: Profile; onEdit?: () => void }) {
  return (
    <Card>
      <div className="flex items-center justify-between">
        <h2 className="text-lg font-bold">{t("member.body")}</h2>
        {onEdit && (
          <button onClick={onEdit} className="rounded-full p-2 text-muted" aria-label="edit">
            <Icon name="edit" />
          </button>
        )}
      </div>
      <div className="mt-1 text-sm text-muted">
        {t(`profile.sex.${p.sex}` as MessageKey)} · {t("family.age", { n: p.age })} · {num(p.heightCm)} см · {num(p.weightKg)} кг
      </div>
      <div className="text-sm text-muted">{t(`profile.pal.${p.basePal.toFixed(1)}` as MessageKey)}</div>
    </Card>
  );
}

function BodyEdit({ profile: p, parent, onDone }: { profile: Profile; parent: boolean; onDone: () => void }) {
  const save = useSaveProfile();
  const { data: g } = useTargets(p.id);
  return (
    <Screen title={p.name} onBack={onDone}>
      <BodyForm
        initial={p}
        teenControls={parent}
        busy={save.isPending}
        submitLabel={t("profile.save")}
        onSubmit={async (input) => {
          await save.mutateAsync({ id: p.id, input });
          onDone();
        }}
      />
      <ErrorLine error={save.error} />
      {g && (
        <p className="mt-3 text-center text-sm text-muted">
          {t("profile.targets")}: {int(g.kcal)} {t("n.kcal")}, {t(`profile.formula.${g.bmrFormula}` as MessageKey)}
        </p>
      )}
    </Screen>
  );
}

/** Name, sex, birthday, height, weight, an ordinary day's activity. */
export function BodyForm({
  initial,
  onSubmit,
  submitLabel,
  busy,
  teenControls,
  fixedName,
}: {
  initial: Partial<Omit<ProfileInput, "goal">> | null;
  onSubmit: (p: ProfileInput) => void;
  submitLabel: string;
  busy?: boolean;
  teenControls?: boolean;
  fixedName?: string;
}) {
  const [f, setF] = useState<ProfileInput>({
    name: initial?.name ?? fixedName ?? "",
    sex: initial?.sex ?? "FEMALE",
    birthDate: initial?.birthDate ?? "",
    heightCm: initial?.heightCm ?? 0,
    weightKg: initial?.weightKg ?? 0,
    basePal: initial?.basePal ?? 1.5,
    exerciseFactor: initial?.exerciseFactor ?? null,
    teenView: initial?.teenView ?? "FULL",
    color: initial?.color ?? COLORS[Math.floor(Math.random() * COLORS.length)],
  });
  const up = <K extends keyof ProfileInput>(k: K, v: ProfileInput[K]) => setF({ ...f, [k]: v });
  const age = f.birthDate ? ageOf(f.birthDate) : 99;

  function submit(e: FormEvent) {
    e.preventDefault();
    onSubmit(f);
  }

  return (
    <form onSubmit={submit} className="space-y-4">
      <Card className="space-y-3">
        <Field label="profile.name">
          <input className="field" value={f.name} onChange={(e) => up("name", e.target.value)} required maxLength={60} />
        </Field>
        <div className="flex gap-2">
          {COLORS.map((c) => (
            <button
              type="button"
              key={c}
              onClick={() => up("color", c)}
              className={`h-8 w-8 rounded-full transition ${f.color === c ? "ring-2 ring-ink ring-offset-2 ring-offset-bg" : ""}`}
              style={{ background: c }}
              aria-label={c}
            />
          ))}
        </div>
        <Segmented<Sex> value={f.sex} options={["FEMALE", "MALE"]} label={(s) => t(`profile.sex.${s}` as MessageKey)} onChange={(v) => up("sex", v)} />
        <Field label="profile.birthDate">
          <input className="field" type="date" lang="ru" value={f.birthDate} max={new Date().toISOString().slice(0, 10)} onChange={(e) => up("birthDate", e.target.value)} required />
        </Field>
        <div className="grid grid-cols-2 gap-3">
          <Field label="profile.height">
            <input className="field" type="number" step="0.5" min={80} max={250} inputMode="decimal" value={f.heightCm || ""} onChange={(e) => up("heightCm", Number(e.target.value))} required />
          </Field>
          <Field label="profile.weight">
            <input className="field" type="number" step="0.1" min={20} max={300} inputMode="decimal" value={f.weightKg || ""} onChange={(e) => up("weightKg", Number(e.target.value))} required />
          </Field>
        </div>
      </Card>

      <Card className="space-y-2">
        <h3 className="font-bold">{t("profile.pal")}</h3>
        {PALS.map((p) => (
          <button
            type="button"
            key={p}
            onClick={() => up("basePal", p)}
            className={`flex w-full items-center gap-3 rounded-2xl border-2 px-3 py-2.5 text-left text-sm font-semibold transition ${f.basePal === p ? "border-accent bg-accent/10" : "border-line"}`}
          >
            <span className={`h-4 w-4 shrink-0 rounded-full border-2 ${f.basePal === p ? "border-accent bg-accent" : "border-line"}`} />
            {t(`profile.pal.${p.toFixed(1)}` as MessageKey)}
          </button>
        ))}
      </Card>

      {teenControls && age < 18 && (
        <Card className="space-y-2">
          <h3 className="font-bold">{t("profile.teenView")}</h3>
          <Segmented<TeenView> value={f.teenView} options={["FULL", "NO_NUMBERS", "HABITS"]} label={(s) => t(`profile.teenView.${s}` as MessageKey)} onChange={(v) => up("teenView", v)} />
        </Card>
      )}

      <button className="btn w-full" disabled={busy}>
        {submitLabel}
      </button>
    </form>
  );
}

function AccessCard({ profile: p }: { profile: Profile }) {
  const set = useSetAccess(p.id);
  const remove = useRemoveAccess(p.id);
  const [open, setOpen] = useState(false);
  const [login, setLogin] = useState("");
  const [password, setPassword] = useState("");
  const [parent, setParent] = useState(p.parent);

  async function submit(e: FormEvent) {
    e.preventDefault();
    await set.mutateAsync(p.login ? { password: password || undefined, parent } : { login, password, parent });
    setOpen(false);
    setPassword("");
  }

  return (
    <Card className="space-y-3">
      <h2 className="text-lg font-bold">{t("member.access")}</h2>
      <p className="text-sm text-muted">{p.login ? t("member.accessHas", { login: p.login }) : t("member.accessNone")}</p>
      {!open ? (
        <button className="btn btn-ghost w-full" onClick={() => setOpen(true)}>
          {p.login ? t("member.newPassword") : t("member.giveAccess")}
        </button>
      ) : (
        <form onSubmit={submit} className="space-y-3">
          {!p.login && (
            <Field label="login.login">
              <input className="field" value={login} onChange={(e) => setLogin(e.target.value.trim())} pattern="[a-zA-Z0-9._\-]{2,32}" autoCapitalize="none" required />
            </Field>
          )}
          <Field label={p.login ? "member.newPassword" : "member.password"}>
            <input className="field" type="text" value={password} onChange={(e) => setPassword(e.target.value)} minLength={6} required={!p.login} autoComplete="new-password" />
          </Field>
          {!p.me && (
            <label className="flex items-center gap-3 text-sm font-semibold">
              <input type="checkbox" className="h-5 w-5 accent-[var(--accent)]" checked={parent} onChange={(e) => setParent(e.target.checked)} />
              {t("member.parentRole")}
            </label>
          )}
          <button className="btn w-full" disabled={set.isPending}>
            {t("member.saveAccess")}
          </button>
        </form>
      )}
      <ErrorLine error={set.error ?? remove.error} />
      {p.login && !p.me && (
        <button
          className="w-full py-1 text-sm font-semibold text-danger"
          onClick={() => {
            if (confirm(`${t("member.removeAccess")}: ${p.name}?`)) remove.mutate();
          }}
        >
          {t("member.removeAccess")}
        </button>
      )}
    </Card>
  );
}

export function ErrorLine({ error }: { error: unknown }) {
  if (!error) return null;
  const code = error instanceof ApiError ? error.code : "generic";
  const key = `error.${code}` as MessageKey;
  return <p className="mt-3 text-center text-sm font-semibold text-danger">{t(key) === key ? t("error.generic") : t(key)}</p>;
}

export function Field({ label, children }: { label: MessageKey; children: React.ReactNode }) {
  return (
    <label className="block">
      <span className="mb-1 block text-sm font-semibold">{t(label)}</span>
      {children}
    </label>
  );
}

export function Segmented<T extends string>({ value, options, label, onChange }: { value: T; options: T[]; label: (v: T) => string; onChange: (v: T) => void }) {
  return (
    <div className="flex rounded-full bg-accent/10 p-1">
      {options.map((o) => (
        <button
          type="button"
          key={o}
          onClick={() => onChange(o)}
          className={`flex-1 rounded-full px-3 py-2 text-sm font-semibold transition ${o === value ? "bg-accent text-accent-ink shadow" : "text-accent"}`}
        >
          {label(o)}
        </button>
      ))}
    </div>
  );
}

export function ageOf(birthDate: string) {
  const b = new Date(birthDate + "T12:00:00");
  const now = new Date();
  let age = now.getFullYear() - b.getFullYear();
  if (now.getMonth() < b.getMonth() || (now.getMonth() === b.getMonth() && now.getDate() < b.getDate())) age--;
  return age;
}

function dateLabel(iso: string) {
  return new Date(iso + "T12:00:00").toLocaleDateString("ru-RU", { day: "numeric", month: "short", year: "numeric" });
}

/** Everyone's today at a glance; a tap opens that person's diary. No ranking, the family's own order. */
function Overview() {
  const today = isoDay(new Date());
  const { data } = useFamilyOverview(today);
  const { data: profiles } = useProfiles();
  const navigate = useNavigate();
  if (!data) return <div className="skeleton h-48 rounded-3xl" />;
  const open = (id: string) => {
    try {
      localStorage.setItem("nyam.profile", id);
    } catch {
      /* private mode */
    }
    navigate("/");
  };
  return (
    <section>
      <h2 className="mb-2 px-1 text-[13px] font-bold uppercase tracking-wider text-ink-2">{t("family.today")}</h2>
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-3">
        {data.map((m) => {
          const p = profiles?.find((x) => x.id === m.profileId);
          const hide = m.self && m.age < 18 && m.teenView !== "FULL";
          const pct = m.targetKcal ? Math.round((m.kcal / m.targetKcal) * 100) : 0;
          return (
            <button key={m.profileId} onClick={() => open(m.profileId)} className="glass press rise flex flex-col rounded-3xl p-4 text-left">
              <div className="flex w-full items-center gap-2">
                {p ? <Avatar profile={p} size={28} /> : null}
                <span className="min-w-0 flex-1 truncate text-[15px] font-extrabold">{m.name}</span>
                {m.streak > 1 && (
                  <span className="flex items-center gap-0.5 text-xs font-extrabold" style={{ color: "var(--energy)" }}>
                    <Icon name="flame" size={14} />
                    {m.streak}
                  </span>
                )}
              </div>
              <div className="my-3 flex items-center gap-3">
                <MiniRing value={m.kcal} target={m.targetKcal} color="var(--energy)" size={56} stroke={7}>
                  {!hide && <span className="num text-[13px] font-extrabold">{pct}%</span>}
                </MiniRing>
                <div className="min-w-0 flex-1 space-y-1.5">
                  <Bar value={m.protein} target={m.targetProtein} color="var(--protein)" label={t("n.protein1")} />
                  <Bar value={m.fiber} target={m.targetFiber} color="var(--fiber)" label="К" />
                  <Bar value={m.waterMl} target={m.targetWaterMl} color="var(--water)" label="В" />
                </div>
              </div>
              <div className="text-xs font-semibold text-ink-2">{m.logged ? (m.lastAt ? t("family.last", { time: m.lastAt }) : t("family.week", { k: m.weekFullDays })) : t("family.nothing")}</div>
              {m.topTip && tipText(m.topTip) && <div className="mt-1 line-clamp-2 text-xs font-semibold" style={{ color: tipLook(m.topTip).color }}>{tipText(m.topTip)!.title}</div>}
            </button>
          );
        })}
      </div>
    </section>
  );
}

function Bar({ value, target, color, label }: { value: number; target: number; color: string; label: string }) {
  return (
    <div className="flex items-center gap-1.5">
      <span className="w-3 text-[10px] font-extrabold text-ink-3">{label}</span>
      <div className="h-1.5 flex-1 overflow-hidden rounded-full" style={{ background: `color-mix(in oklab, ${color} 16%, transparent)` }}>
        <div className="h-full rounded-full" style={{ width: `${Math.min(100, (value / (target || 1)) * 100)}%`, background: color }} />
      </div>
    </div>
  );
}

/** What a person does not eat or likes: the planner and the assistant keep to it. */
function PrefsCard({ profile }: { profile: Profile }) {
  const { data } = usePrefs(profile.id);
  const save = useSetPrefs(profile.id);
  const [draft, setDraft] = useState<{ dislikes: string; likes: string } | null>(null);
  const v = draft ?? data ?? { dislikes: "", likes: "" };
  const changed = draft != null && (draft.dislikes !== (data?.dislikes ?? "") || draft.likes !== (data?.likes ?? ""));
  return (
    <Card className="space-y-3">
      <div>
        <h2 className="text-lg font-bold">{t("prefs.title")}</h2>
        <p className="text-[13px] font-medium text-ink-2">{t("prefs.hint")}</p>
      </div>
      <label className="block">
        <span className="mb-1 block text-[13px] font-semibold text-ink-2">{t("prefs.dislikes")}</span>
        <input className="field w-full" disabled={!profile.editable} placeholder={t("prefs.dislikesPlaceholder")} value={v.dislikes} maxLength={500} onChange={(e) => setDraft({ ...v, dislikes: e.target.value })} />
      </label>
      <label className="block">
        <span className="mb-1 block text-[13px] font-semibold text-ink-2">{t("prefs.likes")}</span>
        <input className="field w-full" disabled={!profile.editable} placeholder={t("prefs.likesPlaceholder")} value={v.likes} maxLength={500} onChange={(e) => setDraft({ ...v, likes: e.target.value })} />
      </label>
      {profile.editable && changed && (
        <button className="btn w-full" disabled={save.isPending} onClick={() => save.mutate(v, { onSuccess: () => setDraft(null) })}>
          {t("prefs.save")}
        </button>
      )}
    </Card>
  );
}
