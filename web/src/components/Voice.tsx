import { t } from "../i18n";
import type { MessageKey } from "../i18n/ru";
import type { VoiceId, VoicePreset } from "../lib/voice";
import { Icon } from "./Icon";

/** The microphone in a composer: red and pulsing while it listens; a tap stops early. */
export function MicButton({ listening, onClick }: { listening: boolean; onClick: () => void }) {
  return (
    <button
      type="button"
      onClick={onClick}
      className={`relative shrink-0 rounded-full p-3 ${listening ? "text-white" : "bg-accent p-3 text-accent-ink"}`}
      style={listening ? { background: "var(--bad)" } : undefined}
      aria-label={listening ? t("voice.stopListening") : t("voice.dictate")}
      title={listening ? t("voice.stopListening") : t("voice.dictate")}
    >
      {listening && <span className="absolute inset-0 animate-ping rounded-full opacity-40" style={{ background: "var(--bad)" }} />}
      <Icon name={listening ? "stop" : "mic"} size={20} />
    </button>
  );
}

const KNOWN = ["not-allowed", "service-not-allowed", "audio-capture", "network", "language-not-supported"];

export function voiceError(code: string) {
  return t(`voice.error.${KNOWN.includes(code) ? code : "generic"}` as MessageKey);
}

/** «Мягкий · Бодрый · Низкий». */
export function VoiceChips({ presets, value, onChange }: { presets: VoicePreset[]; value: VoiceId; onChange: (id: VoiceId) => void }) {
  return (
    <div className="flex justify-center gap-2" role="radiogroup" aria-label={t("voice.voice")}>
      {presets.map((p) => (
        <button
          key={p.id}
          type="button"
          role="radio"
          aria-checked={p.id === value}
          onClick={() => onChange(p.id)}
          className={`press rounded-full px-3.5 py-1.5 text-[13px] font-bold ${p.id === value ? "bg-accent text-accent-ink" : "glass"}`}
        >
          {t(`voice.preset.${p.id}` as MessageKey)}
        </button>
      ))}
    </div>
  );
}
