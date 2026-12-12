import type { Tip } from "../api/types";
import { t } from "../i18n";
import { tipLook, tipText } from "../lib/tips";
import { Icon } from "./Icon";

/** One piece of advice: a tinted icon tile, a short title and one or two lines of text. */
export function TipCard({ tip, onDismiss, flat, action }: { tip: Tip; onDismiss?: () => void; flat?: boolean; action?: { label: string; run: () => void; busy?: boolean } }) {
  const text = tipText(tip);
  if (!text) return null;
  const look = tipLook(tip);
  return (
    <div className={`${flat ? "" : "glass rounded-3xl"} rise flex gap-3 p-4`}>
      <span className="grid size-10 shrink-0 place-items-center rounded-xl" style={{ background: `color-mix(in oklab, ${look.color} 14%, transparent)`, color: look.color }}>
        <Icon name={look.icon} size={20} />
      </span>
      <div className="min-w-0 flex-1">
        <div className="text-[15px] font-extrabold leading-5">{text.title}</div>
        <p className="mt-0.5 text-[13px] font-medium leading-[18px] text-ink-2">{text.text}</p>
        {action && (
          <button
            onClick={action.run}
            disabled={action.busy}
            className="mt-2 inline-flex h-8 max-w-full items-center gap-1 truncate rounded-full px-3 text-[13px] font-bold disabled:opacity-60"
            style={{ background: `color-mix(in oklab, ${look.color} 14%, transparent)`, color: look.color }}
          >
            {action.label}
          </button>
        )}
      </div>
      {onDismiss && (
        <button onClick={onDismiss} className="-mr-1 -mt-1 grid size-8 shrink-0 place-items-center rounded-full text-ink-3" aria-label={t("tip.dismiss")} title={t("tip.dismiss")}>
          <Icon name="close" size={16} />
        </button>
      )}
    </div>
  );
}
