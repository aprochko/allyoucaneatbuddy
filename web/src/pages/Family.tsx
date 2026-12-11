import { useState, type FormEvent } from "react";
import { useDeleteProfile, useMe, useProfiles, useSaveProfile, useTargets, useUsers } from "../api/hooks";
import type { Goal, Profile, ProfileInput, Sex, TeenView } from "../api/types";
import { Icon } from "../components/Icon";
import { Avatar } from "../components/ProfileChips";
import { Card, Screen } from "../components/Screen";
import { int, num, t } from "../i18n";
import type { MessageKey } from "../i18n/ru";

const PALS = [1.4, 1.5, 1.6, 1.8, 2.0];
const COLORS = ["#10b981", "#0ea5e9", "#8b5cf6", "#f43f5e", "#f59e0b", "#14b8a6", "#ec4899", "#64748b"];

export function Family() {
  const { data: me } = useMe();
  const { data: profiles } = useProfiles();
  const [editing, setEditing] = useState<Profile | "new" | null>(null);

  if (editing) {
    return (
      <Screen title={editing === "new" ? t("family.add") : editing.name}>
        <ProfileForm profile={editing === "new" ? null : editing} isAdmin={me?.role === "ADMIN"} meId={me?.id} onDone={() => setEditing(null)} />
      </Screen>
    );
  }

  return (
    <Screen
      title={t("family.title")}
      action={
        <button onClick={() => setEditing("new")} className="btn btn-ghost !px-4 !py-2">
          <Icon name="plus" size={18} /> {t("family.add")}
        </button>
      }
    >
      <div className="space-y-3">
        {(profiles ?? []).map((p) => (
          <ProfileCard key={p.id} profile={p} onEdit={() => setEditing(p)} />
        ))}
      </div>
    </Screen>
  );
}

function ProfileCard({ profile: p, onEdit }: { profile: Profile; onEdit: () => void }) {
  const { data: g } = useTargets(p.id);
  return (
    <Card className="!p-4">
      <div className="flex items-center gap-3">
        <Avatar profile={p} size={48} />
        <div className="min-w-0 flex-1">
          <div className="text-lg font-bold">{p.name}</div>
          <div className="text-sm text-muted">
            {t("family.age", { n: p.age })} · {num(p.heightCm)} см · {num(p.weightKg)} кг{p.teen ? ` · ${t("family.teen")}` : ""}
          </div>
          {g && (
            <div className="mt-1 text-sm font-semibold">
              {int(g.kcal)} {t("n.kcal")} · {t("n.protein")} {int(g.proteinG)} {t("n.g")} · {t("n.fiber")} {int(g.fiberG)} {t("n.g")}
            </div>
          )}
        </div>
        {p.editable && (
          <button onClick={onEdit} className="rounded-full p-2 text-muted" aria-label="edit">
            <Icon name="edit" />
          </button>
        )}
      </div>
    </Card>
  );
}

function ProfileForm({ profile, isAdmin, meId, onDone }: { profile: Profile | null; isAdmin: boolean; meId?: string; onDone: () => void }) {
  const save = useSaveProfile();
  const del = useDeleteProfile();
  const { data: users } = useUsers(isAdmin);
  const [f, setF] = useState<ProfileInput>(
    profile ?? {
      userId: isAdmin ? null : (meId ?? null),
      name: "",
      sex: "FEMALE",
      birthDate: "2012-01-01",
      heightCm: 160,
      weightKg: 50,
      basePal: 1.5,
      goal: "MAINTAIN",
      exerciseFactor: null,
      teenView: "FULL",
      color: COLORS[0],
    },
  );
  const { data: g } = useTargets(profile?.id);
  const up = <K extends keyof ProfileInput>(k: K, v: ProfileInput[K]) => setF({ ...f, [k]: v });
  const age = Math.floor((Date.now() - new Date(f.birthDate).getTime()) / (365.25 * 864e5));

  async function submit(e: FormEvent) {
    e.preventDefault();
    await save.mutateAsync({ id: profile?.id, input: f });
    onDone();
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
        <div className="grid grid-cols-3 gap-3">
          <Field label="profile.birthDate">
            <input className="field" type="date" value={f.birthDate} onChange={(e) => up("birthDate", e.target.value)} required />
          </Field>
          <Field label="profile.height">
            <input className="field" type="number" step="0.5" inputMode="decimal" value={f.heightCm} onChange={(e) => up("heightCm", Number(e.target.value))} required />
          </Field>
          <Field label="profile.weight">
            <input className="field" type="number" step="0.1" inputMode="decimal" value={f.weightKg} onChange={(e) => up("weightKg", Number(e.target.value))} required />
          </Field>
        </div>
      </Card>

      <Card className="space-y-3">
        <Field label="profile.pal">
          <select className="field" value={f.basePal} onChange={(e) => up("basePal", Number(e.target.value))}>
            {PALS.map((p) => (
              <option key={p} value={p}>
                {p.toFixed(1)} — {t(`profile.pal.${p.toFixed(1)}` as MessageKey)}
              </option>
            ))}
          </select>
        </Field>
        <Field label="profile.goal">
          <Segmented<Goal> value={f.goal} options={["LOSE", "MAINTAIN", "GAIN"]} label={(s) => t(`profile.goal.${s}` as MessageKey)} onChange={(v) => up("goal", v)} />
        </Field>
        {isAdmin && age < 18 && (
          <Field label="profile.teenView">
            <Segmented<TeenView>
              value={f.teenView}
              options={["FULL", "NO_NUMBERS", "HABITS"]}
              label={(s) => t(`profile.teenView.${s}` as MessageKey)}
              onChange={(v) => up("teenView", v)}
            />
          </Field>
        )}
        {isAdmin && (
          <Field label="profile.user">
            <select className="field" value={f.userId ?? ""} onChange={(e) => up("userId", e.target.value || null)}>
              <option value="">{t("profile.noUser")}</option>
              {(users ?? []).map((u) => (
                <option key={u.id} value={u.id}>
                  {u.name} ({u.login})
                </option>
              ))}
            </select>
          </Field>
        )}
      </Card>

      {g && (
        <Card>
          <h2 className="mb-1 text-lg font-bold">{t("profile.targets")}</h2>
          <p className="mb-3 text-sm text-muted">{t(`profile.formula.${g.bmrFormula}` as MessageKey)}</p>
          <div className="grid grid-cols-2 gap-2 text-sm">
            <span>{t("n.kcal")}</span>
            <b className="text-right">{int(g.kcal)}</b>
            <span>{t("n.protein")}</span>
            <b className="text-right">{int(g.proteinG)} {t("n.g")}</b>
            <span>{t("n.fat")}</span>
            <b className="text-right">{int(g.fatG)} {t("n.g")}</b>
            <span>{t("n.carbs")}</span>
            <b className="text-right">{int(g.carbsG)} {t("n.g")}</b>
            <span>{t("n.fiber")}</span>
            <b className="text-right">{int(g.fiberG)} {t("n.g")}</b>
          </div>
          {g.notes.map((n) => (
            <p key={n} className="mt-2 text-sm text-muted">
              {t(`note.${n}` as MessageKey)}
            </p>
          ))}
        </Card>
      )}

      <button className="btn w-full" disabled={save.isPending}>
        {t("profile.save")}
      </button>
      {profile && isAdmin && (
        <button
          type="button"
          className="w-full py-2 text-sm font-semibold text-danger"
          onClick={async () => {
            if (confirm(`${t("profile.delete")}: ${profile.name}?`)) {
              await del.mutateAsync(profile.id);
              onDone();
            }
          }}
        >
          {t("profile.delete")}
        </button>
      )}
    </form>
  );
}

function Field({ label, children }: { label: MessageKey; children: React.ReactNode }) {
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
