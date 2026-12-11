import { useState } from "react";
import { Link } from "react-router";
import { useDay, useDeleteMeal, useMe, useProfiles } from "../api/hooks";
import { MEALS, type Entry, type Profile } from "../api/types";
import { Icon } from "../components/Icon";
import { MacroBar } from "../components/MacroBar";
import { ProfileChips } from "../components/ProfileChips";
import { Rings } from "../components/Rings";
import { Card, Screen } from "../components/Screen";
import { dayLabel, int, isoDay, num, t } from "../i18n";
import type { MessageKey } from "../i18n/ru";
import { useSelectedProfile } from "../lib/selected";

export function Today() {
  const { data: me } = useMe();
  const { data: profiles } = useProfiles();
  const [profile, select] = useSelectedProfile(me, profiles);
  const today = isoDay(new Date());
  const [day, setDay] = useState(today);
  const shift = (d: number) => {
    const x = new Date(day + "T12:00:00");
    x.setDate(x.getDate() + d);
    setDay(isoDay(x));
  };

  if (profiles && profiles.length === 0) {
    return (
      <Screen title={t("tab.today")}>
        <Card>
          <p className="mb-4">{t("today.noProfile")}</p>
          <Link to="/family" className="btn">
            {t("family.add")}
          </Link>
        </Card>
      </Screen>
    );
  }

  return (
    <Screen
      title={
        <span className="flex items-center gap-1">
          <button onClick={() => shift(-1)} className="rounded-full p-1 text-muted" aria-label="←">
            <Icon name="left" />
          </button>
          {dayLabel(day, today)}
          {day < today && (
            <button onClick={() => shift(1)} className="rounded-full p-1 text-muted" aria-label="→">
              <Icon name="right" />
            </button>
          )}
        </span>
      }
    >
      <div className="mb-4">
        <ProfileChips profiles={profiles ?? []} current={profile} onSelect={select} />
      </div>
      {profile && <DayCard profile={profile} day={day} meId={me?.id} />}
    </Screen>
  );
}

function DayCard({ profile, day, meId }: { profile: Profile; day: string; meId?: string }) {
  const { data } = useDay(profile.id, day);
  const del = useDeleteMeal();
  // A teen looking at their own diary sees what the parents chose (docs/research.md 10.5).
  const own = profile.userId === meId;
  const hideNumbers = profile.teen && own && profile.teenView !== "FULL";
  if (!data) return <div className="h-80 animate-pulse rounded-[28px] bg-surface/40" />;
  const { totals: s, targets: g } = data;

  return (
    <div className="space-y-4">
      <Card className="flex flex-col items-center gap-5">
        <Rings
          hideNumbers={hideNumbers}
          kcal={{ value: s.kcal, target: g.kcal, color: "var(--accent)" }}
          rings={[
            { value: s.protein, target: g.proteinG, color: "var(--protein)" },
            { value: s.fiber, target: g.fiberG, color: "var(--fiber)" },
          ]}
        />
        {!hideNumbers && (
          <div className="flex w-full justify-around text-center text-sm">
            <Stat label={t("today.eaten")} value={`${int(s.kcal)}`} />
            <Stat label={t("today.target")} value={`${int(g.kcal)}`} />
          </div>
        )}
        <div className="w-full space-y-3">
          <MacroBar label={t("n.protein")} value={s.protein} target={g.proteinG} color="var(--protein)" />
          {!hideNumbers && <MacroBar label={t("n.fat")} value={s.fat} target={g.fatG} color="var(--fat)" />}
          {!hideNumbers && <MacroBar label={t("n.carbs")} value={s.carbs} target={g.carbsG} color="var(--carbs)" />}
          <MacroBar label={t("n.fiber")} value={s.fiber} target={g.fiberG} color="var(--fiber)" />
        </div>
      </Card>

      {data.entries.length === 0 ? (
        <Card>
          <p className="text-muted">{t("today.empty")}</p>
        </Card>
      ) : (
        MEALS.map((meal) => {
          const entries = data.entries.filter((e) => e.meal === meal);
          if (entries.length === 0) return null;
          const kcal = entries.flatMap((e) => e.items).reduce((a, i) => a + i.amounts.kcal, 0);
          return (
            <Card key={meal}>
              <div className="mb-2 flex items-baseline justify-between">
                <h2 className="text-lg font-bold">{t(`meal.${meal}` as MessageKey)}</h2>
                {!hideNumbers && <span className="text-sm text-muted">{int(kcal)} {t("n.kcal")}</span>}
              </div>
              <ul className="divide-y divide-line">
                {entries.map((e) => (
                  <EntryRow key={e.id} entry={e} hideNumbers={hideNumbers} canEdit={profile.editable} onDelete={() => del.mutate(e.id)} />
                ))}
              </ul>
            </Card>
          );
        })
      )}

      <Card>
        <h2 className="mb-3 text-lg font-bold">{t("today.micro")}</h2>
        <div className="grid grid-cols-2 gap-x-4 gap-y-3">
          {Object.entries(g.micro).map(([key, target]) => (
            <MacroBar
              key={key}
              label={t(`n.${key}` as MessageKey)}
              value={s.nutrients[key] ?? 0}
              target={target}
              color="var(--accent)"
              unit={t(key.endsWith("_ug") ? "unit.ug" : "unit.mg")}
            />
          ))}
        </div>
      </Card>
    </div>
  );
}

function EntryRow({ entry, hideNumbers, canEdit, onDelete }: { entry: Entry; hideNumbers: boolean; canEdit: boolean; onDelete: () => void }) {
  return (
    <li className="flex items-center gap-3 py-2.5">
      <div className="min-w-0 flex-1">
        {entry.items.map((i) => (
          <div key={i.id} className="flex justify-between gap-2">
            <span className="truncate">{i.name}</span>
            <span className="shrink-0 text-sm text-muted tabular-nums">
              {num(i.grams)} {t("n.g")}
              {!hideNumbers && ` · ${int(i.amounts.kcal)}`}
            </span>
          </div>
        ))}
      </div>
      {canEdit && (
        <button onClick={onDelete} className="rounded-full p-2 text-muted hover:text-danger" aria-label={t("today.delete")}>
          <Icon name="trash" size={18} />
        </button>
      )}
    </li>
  );
}

function Stat({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <div className="text-lg font-bold">{value}</div>
      <div className="text-muted">{label}</div>
    </div>
  );
}
