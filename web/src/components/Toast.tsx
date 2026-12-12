import { useSyncExternalStore } from "react";

/** One toast at a time, at the bottom above the tab bar: «Удалено · Отменить». */
interface ToastState {
  id: number;
  text: string;
  action?: { label: string; run: () => void };
}

let current: ToastState | null = null;
let timer: ReturnType<typeof setTimeout> | undefined;
const listeners = new Set<() => void>();
const emit = () => listeners.forEach((l) => l());

export function toast(text: string, action?: ToastState["action"], ms = 4000) {
  current = { id: Date.now(), text, action };
  clearTimeout(timer);
  timer = setTimeout(() => {
    current = null;
    emit();
  }, ms);
  emit();
  navigator.vibrate?.(8);
}

export function Toaster() {
  const state = useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    () => current,
  );
  if (!state) return null;
  return (
    <div className="pointer-events-none fixed inset-x-0 bottom-[calc(96px+env(safe-area-inset-bottom))] z-50 flex justify-center px-4">
      <div key={state.id} role="status" className="float rise pointer-events-auto flex items-center gap-3 rounded-full py-2.5 pl-5 pr-2.5 text-sm font-semibold">
        <span>{state.text}</span>
        {state.action && (
          <button
            className="rounded-full bg-accent-soft px-3 py-1.5 font-bold text-accent"
            style={{ background: "var(--accent-soft)" }}
            onClick={() => {
              state.action!.run();
              current = null;
              emit();
            }}
          >
            {state.action.label}
          </button>
        )}
      </div>
    </div>
  );
}
