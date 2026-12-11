import { int, t } from "../i18n";

interface Ring {
  value: number;
  target: number;
  color: string;
}

/**
 * Concentric progress rings: energy outside, then protein and fibre. A ring past 100 % keeps going round in a
 * deeper shade, so «over» is visible without red alarms.
 */
export function Rings({ kcal, rings, hideNumbers }: { kcal: Ring; rings: Ring[]; hideNumbers?: boolean }) {
  const all = [kcal, ...rings];
  const size = 230;
  const stroke = 14;
  const gap = 5;
  const left = kcal.target - kcal.value;
  return (
    <div className="relative grid place-items-center" style={{ width: size, height: size }}>
      <svg width={size} height={size} className="-rotate-90">
        {all.map((r, i) => {
          const radius = size / 2 - stroke / 2 - i * (stroke + gap);
          const c = 2 * Math.PI * radius;
          const frac = r.target > 0 ? r.value / r.target : 0;
          const main = Math.min(frac, 1);
          const extra = Math.max(0, Math.min(frac - 1, 1));
          return (
            <g key={i}>
              <circle r={radius} cx={size / 2} cy={size / 2} fill="none" stroke={r.color} strokeOpacity={0.15} strokeWidth={stroke} />
              <circle
                r={radius}
                cx={size / 2}
                cy={size / 2}
                fill="none"
                stroke={r.color}
                strokeWidth={stroke}
                strokeLinecap="round"
                strokeDasharray={`${c * main} ${c}`}
                style={{ transition: "stroke-dasharray .8s cubic-bezier(.2,.8,.2,1)" }}
              />
              {extra > 0 && (
                <circle
                  r={radius}
                  cx={size / 2}
                  cy={size / 2}
                  fill="none"
                  stroke={r.color}
                  strokeWidth={stroke}
                  strokeLinecap="round"
                  strokeDasharray={`${c * extra} ${c}`}
                  style={{ filter: "brightness(.7)" }}
                />
              )}
            </g>
          );
        })}
      </svg>
      {!hideNumbers && (
        <div className="absolute inset-0 grid place-items-center text-center">
          <div>
            <div className="text-3xl font-extrabold tracking-tight">{int(Math.abs(left))}</div>
            <div className="text-xs font-semibold text-muted">
              {t("n.kcal")} {left >= 0 ? t("today.left") : t("today.over")}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
