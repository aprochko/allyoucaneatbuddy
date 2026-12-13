import { useEffect, useRef, useState, type FormEvent } from "react";
import { createPortal } from "react-dom";
import { t } from "../i18n";
import { barcodeReader, validCode } from "../lib/barcode";
import { Icon } from "./Icon";

/**
 * Full-screen camera with a frame for the barcode; reads it on its own and hands over the code. Typing the digits is
 * the fallback (no camera, no permission, a crumpled code).
 */
export function BarcodeScanner({ onCode, onClose }: { onCode: (code: string) => void; onClose: () => void }) {
  const video = useRef<HTMLVideoElement>(null);
  const [problem, setProblem] = useState<"camera" | "reader" | null>(null);
  const [typing, setTyping] = useState(false);
  const [typed, setTyped] = useState("");
  const done = useRef(false);
  const handler = useRef(onCode);
  handler.current = onCode;

  useEffect(() => {
    let stream: MediaStream | null = null;
    let timer = 0;
    let stopped = false;
    (async () => {
      try {
        stream = await navigator.mediaDevices.getUserMedia({
          video: { facingMode: { ideal: "environment" }, width: { ideal: 1920 }, height: { ideal: 1080 } },
          audio: false,
        });
      } catch {
        if (!stopped) setProblem("camera");
        return;
      }
      if (stopped) return stream.getTracks().forEach((tr) => tr.stop());
      const v = video.current!;
      v.srcObject = stream;
      await v.play().catch(() => undefined);
      let read;
      try {
        read = await barcodeReader();
      } catch {
        if (!stopped) setProblem("reader");
        return;
      }
      const tick = async () => {
        if (stopped || done.current) return;
        const code = await read(v).catch(() => null);
        if (code && !done.current && !stopped) {
          done.current = true;
          navigator.vibrate?.(30);
          handler.current(code);
          return;
        }
        timer = window.setTimeout(tick, 180);
      };
      tick();
    })();
    return () => {
      stopped = true;
      clearTimeout(timer);
      stream?.getTracks().forEach((tr) => tr.stop());
    };
  }, []);

  useEffect(() => {
    const key = (e: KeyboardEvent) => e.key === "Escape" && onClose();
    addEventListener("keydown", key);
    return () => removeEventListener("keydown", key);
  }, [onClose]);

  function submit(e: FormEvent) {
    e.preventDefault();
    const code = typed.replace(/\D/g, "");
    if (validCode(code) && !done.current) {
      done.current = true;
      onCode(code);
    }
  }
  const typedOk = validCode(typed.replace(/\D/g, ""));

  return createPortal(
    <div className="fixed inset-0 z-50 flex flex-col bg-black text-white" role="dialog" aria-modal aria-label={t("scan.title")}>
      <video ref={video} className="absolute inset-0 size-full object-cover" playsInline muted />
      <div className="pointer-events-none absolute inset-0 grid place-items-center">
        <div className="relative h-40 w-[min(80vw,22rem)] rounded-3xl shadow-[0_0_0_100vmax_rgba(0,0,0,.55)]">
          <div className="absolute inset-0 rounded-3xl border-2 border-white/90" />
          {!problem && <div className="scanline absolute inset-x-4 top-1/2 h-0.5 rounded-full bg-[var(--accent)]" />}
        </div>
      </div>
      <div className="relative flex items-center justify-between p-4 pt-[max(env(safe-area-inset-top),1rem)]">
        <h2 className="text-lg font-bold">{t("scan.title")}</h2>
        <button onClick={onClose} className="grid size-10 place-items-center rounded-full bg-white/15" aria-label={t("common.close")}>
          <Icon name="close" />
        </button>
      </div>
      <div className="relative mt-auto space-y-3 p-4 pb-[max(env(safe-area-inset-bottom),1.25rem)]">
        <p className="text-center text-sm text-white/85">
          {problem === "camera" ? t("scan.noCamera") : problem === "reader" ? t("scan.noReader") : t("scan.hint")}
        </p>
        {typing || problem ? (
          <form onSubmit={submit} className="flex gap-2">
            <input
              autoFocus
              className="field flex-1 text-center text-lg tracking-widest text-ink"
              inputMode="numeric"
              placeholder="4600000000000"
              value={typed}
              maxLength={14}
              onChange={(e) => setTyped(e.target.value.replace(/\D/g, ""))}
            />
            <button className="btn shrink-0" disabled={!typedOk}>
              <Icon name="check" size={18} />
            </button>
          </form>
        ) : (
          <button className="mx-auto block rounded-full bg-white/15 px-4 py-2 text-sm font-semibold" onClick={() => setTyping(true)}>
            {t("scan.type")}
          </button>
        )}
      </div>
    </div>,
    document.body,
  );
}
