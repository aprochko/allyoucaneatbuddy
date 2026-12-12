import { useEffect, useState } from "react";

interface Ring {
  value: number;
  target: number;
  color: string;
  /** A second color: the ring is a gradient from color to color2. */
  color2?: string;
}

/**
 * Concentric progress rings: energy outside, then protein and fibre. A ring past 100 % keeps going round in a
 * deeper shade, so «over» is visible without red alarms. The rings grow from zero the first time they are shown.
 */
export function Rings({ rings, size = 132, stroke = 13, gap = 2, label }: { rings: Ring[]; size?: number; stroke?: number; gap?: number; label?: string }) {
  const [shown, setShown] = useState(false);
  useEffect(() => {
    const id = requestAnimationFrame(() => setShown(true));
    return () => cancelAnimationFrame(id);
  }, []);
  const id = `g${size}${stroke}`;
  return (
    <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} className="-rotate-90 shrink-0" role="img" aria-label={label}>
      <defs>
        {rings.map((r, i) =>
          r.color2 ? (
            <linearGradient key={i} id={`${id}-${i}`} x1="0" y1="0" x2="1" y2="1">
              <stop offset="0" stopColor={r.color} />
              <stop offset="1" stopColor={r.color2} />
            </linearGradient>
          ) : null,
        )}
      </defs>
      {rings.map((r, i) => {
        const radius = size / 2 - stroke / 2 - i * (stroke + gap);
        if (radius <= stroke / 2) return null;
        const c = 2 * Math.PI * radius;
        const frac = r.target > 0 ? r.value / r.target : 0;
        const main = shown ? Math.min(frac, 1) : 0;
        const extra = shown ? Math.max(0, Math.min(frac - 1, 1)) : 0;
        const paint = r.color2 ? `url(#${id}-${i})` : r.color;
        return (
          <g key={i}>
            <circle r={radius} cx={size / 2} cy={size / 2} fill="none" stroke={r.color} strokeOpacity={0.14} strokeWidth={stroke} />
            {main > 0.001 && (
              <circle
                r={radius}
                cx={size / 2}
                cy={size / 2}
                fill="none"
                stroke={paint}
                strokeWidth={stroke}
                strokeLinecap="round"
                strokeDasharray={`${c * main} ${c}`}
                style={{ transition: `stroke-dasharray .9s cubic-bezier(.2,.8,.2,1) ${i * 60}ms` }}
              />
            )}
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
                style={{ filter: "brightness(.75)" }}
              />
            )}
          </g>
        );
      })}
    </svg>
  );
}

/** A small single ring, with optional text in the middle. */
export function MiniRing({ value, target, color, size = 28, stroke = 4, children }: { value: number; target: number; color: string; size?: number; stroke?: number; children?: React.ReactNode }) {
  const radius = size / 2 - stroke / 2;
  const c = 2 * Math.PI * radius;
  const frac = target > 0 ? Math.min(value / target, 1) : 0;
  return (
    <span className="relative inline-grid shrink-0 place-items-center" style={{ width: size, height: size }}>
      <svg width={size} height={size} className="-rotate-90">
        <circle r={radius} cx={size / 2} cy={size / 2} fill="none" stroke="var(--surface-3)" strokeWidth={stroke} />
        {frac > 0 && (
          <circle r={radius} cx={size / 2} cy={size / 2} fill="none" stroke={color} strokeWidth={stroke} strokeLinecap="round" strokeDasharray={`${c * frac} ${c}`} style={{ transition: "stroke-dasharray .9s cubic-bezier(.2,.8,.2,1)" }} />
        )}
      </svg>
      {children && <span className="absolute inset-0 grid place-items-center">{children}</span>}
    </span>
  );
}

/** Counts up to {@code value} when it changes (600 ms), unless the user asked for less motion. */
export function useCountUp(value: number, ms = 600): number {
  const [shown, setShown] = useState(value);
  useEffect(() => {
    if (matchMedia("(prefers-reduced-motion: reduce)").matches) {
      setShown(value);
      return;
    }
    const from = shown;
    if (from === value) return;
    const start = performance.now();
    let id = 0;
    const step = (now: number) => {
      const k = Math.min(1, (now - start) / ms);
      const e = 1 - (1 - k) ** 3;
      setShown(from + (value - from) * e);
      if (k < 1) id = requestAnimationFrame(step);
    };
    id = requestAnimationFrame(step);
    return () => cancelAnimationFrame(id);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [value]);
  return shown;
}
