import { ApiError } from "../api/client";
import { useAiStatus, useCreateReview, useReview, useStats } from "../api/hooks";
import type { StatDay } from "../api/types";
import { isoDay, t } from "../i18n";
import type { MessageKey } from "../i18n/ru";
import { addDays } from "../lib/chart";
import { Icon } from "./Icon";

const short = (d: string) => d.slice(5).split("-").reverse().join(".");

/** Full days in the week the review covers: the seven days before today. */
export function reviewFullDays(days: StatDay[], today: string): number {
  const from = addDays(today, -7);
  return days.filter((d) => d.date >= from && d.date < today && d.full).length;
}

/**
 * The AI review of the last week: a calm card with what works, two or three next steps and one idea. Asked for by a
 * tap (it is a paid call), kept on the server for the day.
 */
export function ReviewCard({ profileId }: { profileId: string }) {
  const today = isoDay(new Date());
  const { data: ai } = useAiStatus();
  const enabled = !!ai?.enabled;
  const { data: review } = useReview(profileId, enabled);
  const { data: week } = useStats(enabled ? profileId : undefined, 7, addDays(today, -1));
  const create = useCreateReview(profileId);
  if (!enabled || review === undefined || (!review && !week)) return null;

  const full = week ? reviewFullDays(week.days, today) : 0;

  if (review) {
    const r = review.review;
    return (
      <section className="glass rise overflow-hidden rounded-3xl">
        <div className="glow p-5 pb-4">
          <div className="flex items-center gap-1.5 text-[13px] font-bold text-accent">
            <Icon name="sparkle" size={16} />
            {t("review.title")}
            <span className="ml-auto font-semibold text-ink-3">{t("review.period", { from: short(review.from), to: short(review.to) })}</span>
          </div>
          <h2 className="mt-1.5 text-[20px] font-extrabold leading-6 tracking-tight">{r.title}</h2>
        </div>
        <div className="space-y-4 px-5 pb-5">
          <Part icon="trophy" color="var(--good)" label="review.good">
            <p className="text-[14px] font-medium leading-5">{r.good}</p>
          </Part>
          {r.steps.length > 0 && (
            <Part icon="trend" color="var(--accent)" label="review.steps">
              <ol className="space-y-2">
                {r.steps.map((s, i) => (
                  <li key={i} className="flex gap-2.5 text-[14px] font-medium leading-5">
                    <span className="num grid size-5 shrink-0 place-items-center rounded-full text-[11px] font-extrabold text-accent" style={{ background: "var(--accent-soft)" }}>
                      {i + 1}
                    </span>
                    <span>{s}</span>
                  </li>
                ))}
              </ol>
            </Part>
          )}
          {r.idea && (
            <Part icon="bulb" color="var(--energy)" label="review.idea">
              <p className="text-[14px] font-medium leading-5">{r.idea}</p>
            </Part>
          )}
        </div>
      </section>
    );
  }

  const error = create.error ? `error.${create.error instanceof ApiError ? create.error.code : "generic"}` : null;
  const ready = full >= 4;
  return (
    <section className="glass glow rise rounded-3xl p-5">
      <div className="flex items-start gap-3">
        <span className="grid size-11 shrink-0 place-items-center rounded-2xl text-accent" style={{ background: "var(--accent-soft)" }}>
          <Icon name="sparkle" size={22} />
        </span>
        <div className="min-w-0 flex-1">
          <h2 className="text-[17px] font-extrabold leading-6">{t("review.title")}</h2>
          <p className="mt-0.5 text-[13px] font-medium leading-[18px] text-ink-2">{ready ? t("review.lead") : t("review.needDays", { k: full })}</p>
        </div>
      </div>
      {ready && (
        <button
          className="press mt-4 flex w-full items-center justify-center gap-2 rounded-2xl bg-accent py-3 text-[15px] font-extrabold text-accent-ink disabled:opacity-70"
          disabled={create.isPending}
          onClick={() => create.mutate()}
        >
          {create.isPending ? (
            <>
              <span className="size-4 animate-spin rounded-full border-2 border-current/40 border-t-current" />
              {t("review.thinking")}
            </>
          ) : (
            <>
              <Icon name="sparkle" size={18} />
              {t("review.ask")}
            </>
          )}
        </button>
      )}
      {error && (
        <p className="mt-2 text-center text-[13px] font-semibold" style={{ color: "var(--bad)" }} role="alert">
          {t(error as MessageKey)}
        </p>
      )}
    </section>
  );
}

function Part({ icon, color, label, children }: { icon: "trophy" | "trend" | "bulb"; color: string; label: MessageKey; children: React.ReactNode }) {
  return (
    <div>
      <div className="mb-1.5 flex items-center gap-1.5 text-[12px] font-extrabold uppercase tracking-wide" style={{ color }}>
        <Icon name={icon} size={14} />
        {t(label)}
      </div>
      {children}
    </div>
  );
}
