import { useEffect, type ReactNode } from "react";
import { createPortal } from "react-dom";
import { Icon } from "./Icon";

/** A bottom sheet over a dimmed page; a centered dialog on wide screens. Escape or a tap outside closes it. */
export function Sheet({ title, onClose, children }: { title: ReactNode; onClose: () => void; children: ReactNode }) {
  useEffect(() => {
    const key = (e: KeyboardEvent) => e.key === "Escape" && onClose();
    addEventListener("keydown", key);
    return () => removeEventListener("keydown", key);
  }, [onClose]);
  // In <body>, not where it is used: a parent with a transform or an animation (cards that rise in) makes its own
  // stacking context, and later cards would paint over the sheet.
  return createPortal(
    <div className="fixed inset-0 z-50 flex items-end justify-center sm:items-center" role="dialog" aria-modal>
      <div className="fade absolute inset-0" style={{ background: "var(--scrim)" }} onClick={onClose} />
      <div
        className="sheet relative max-h-[88dvh] w-full max-w-md overflow-y-auto rounded-t-[28px] bg-surface p-5 pb-[max(env(safe-area-inset-bottom),1.25rem)] sm:rounded-[28px]"
        style={{ boxShadow: "var(--shadow-sheet)" }}
      >
        <div className="mx-auto -mt-2 mb-3 h-1.5 w-9 rounded-full bg-surface-3 sm:hidden" />
        <div className="mb-4 flex items-center justify-between gap-3">
          <h2 className="text-xl font-extrabold">{title}</h2>
          <button onClick={onClose} className="grid size-9 place-items-center rounded-full bg-surface-2 text-ink-2" aria-label="✕">
            <Icon name="close" size={18} />
          </button>
        </div>
        {children}
      </div>
    </div>,
    document.body,
  );
}
