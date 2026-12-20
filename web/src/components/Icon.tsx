/** A few line icons (24×24, stroke = currentColor). */
const PATHS = {
  today: "M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0M12 7v5l3 2",
  plus: "M12 5v14M5 12h14",
  mic: "M12 3a3 3 0 0 0-3 3v6a3 3 0 0 0 6 0V6a3 3 0 0 0-3-3M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21M9 21h6",
  headset: "M4 15v-3a8 8 0 0 1 16 0v3M4 15a2 2 0 0 1 2-2h1v6H6a2 2 0 0 1-2-2zM20 15a2 2 0 0 0-2-2h-1v6h1a2 2 0 0 0 2-2zM17 19c0 1.5-2 2-5 2",
  stop: "M7 7h10v10H7z",
  minus: "M5 12h14",
  star: "M12 3.5l2.6 5.3l5.9.9l-4.3 4.1l1 5.8L12 16.9l-5.2 2.7l1-5.8l-4.3-4.1l5.9-.9z",
  bowl: "M3 12h18M4.5 12a7.5 7.5 0 0 0 15 0M9 4.5c-.8 1 .8 2-.1 3M12.5 4c-.8 1 .8 2-.1 3M16 4.5c-.8 1 .8 2-.1 3",
  family: "M9 11a3 3 0 1 0 0-6a3 3 0 0 0 0 6M17 11a2.5 2.5 0 1 0 0-5M3 19c0-3 2.7-5 6-5s6 2 6 5M16 14c2.5 0 5 1.5 5 4.5",
  settings: "M12 15a3 3 0 1 0 0-6a3 3 0 0 0 0 6M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3a1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5a1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8a1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1a1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5a1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1",
  camera: "M4 8h3l2-3h6l2 3h3v11H4zM12 17a3.5 3.5 0 1 0 0-7a3.5 3.5 0 0 0 0 7",
  text: "M5 6h14M5 12h14M5 18h9",
  barcode: "M4 6v12M7 6v12M10 6v12M14 6v12M17 6v12M20 6v12",
  search: "M11 18a7 7 0 1 0 0-14a7 7 0 0 0 0 14M20 20l-3.5-3.5",
  left: "M15 6l-6 6l6 6",
  right: "M9 6l6 6l-6 6",
  trash: "M5 7h14M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3",
  close: "M6 6l12 12M18 6L6 18",
  check: "M5 12l5 5l9-10",
  edit: "M4 20h4L19 9l-4-4L4 16zM14 6l4 4",
  send: "M5 12l15-7l-4 15l-3.5-6.5zM12.5 13.5L20 5",
  move: "M7 4v16M7 20l-3-3M7 20l3-3M17 20V4M17 4l-3 3M17 4l3 3",
  chart: "M4 20V10M10 20V4M16 20v-7M22 20H2",
  bulb: "M9 18h6M10 21h4M12 3a6 6 0 0 0-4 10.5c.7.7 1 1.5 1 2.5h6c0-1 .3-1.8 1-2.5A6 6 0 0 0 12 3",
  chat: "M4 5h16v11H9l-5 4z",
  up: "M6 15l6-6l6 6",
  down: "M6 9l6 6l6-6",
  flame: "M12 3c1 3.5 5 5.5 5 10a5 5 0 0 1-10 0c0-2.5 1.5-4 2.5-5c.2 1.6 1 2.6 2 3c0-3 .5-5.5.5-8",
  trophy: "M8 4h8v5a4 4 0 0 1-8 0zM8 6H5v1a3 3 0 0 0 3 3M16 6h3v1a3 3 0 0 1-3 3M12 13v4M8 21h8M9 17h6v4H9z",
  trend: "M3 17l6-6l4 4l8-8M15 7h6v6",
  alert: "M12 4l9 16H3zM12 10v4M12 17v.5",
  info: "M12 21a9 9 0 1 0 0-18a9 9 0 0 0 0 18M12 11v5M12 8v.5",
  drop: "M12 3c3 4 6 7.5 6 11a6 6 0 0 1-12 0c0-3.5 3-7 6-11",
  sunrise: "M12 3v3M5.6 7.6l1.4 1.4M18.4 7.6L17 9M3 15h2M19 15h2M7 15a5 5 0 0 1 10 0M3 19h18",
  sun: "M12 16a4 4 0 1 0 0-8a4 4 0 0 0 0 8M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4",
  moon: "M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5",
  apple: "M12 7c-1-2-4-2.5-5.5-1S4.5 11 6 15s3.5 5.5 6 4.5c2.5 1 4.5-.5 6-4.5s1-8-.5-9S13 5 12 7M12 7c0-2 1-3.5 3-4",
  cookie: "M12 3a9 9 0 1 0 9 9a3 3 0 0 1-4-3a3 3 0 0 1-3-4a3 3 0 0 1-2-2M8.5 9.5v.5M15 15v.5M9 15v.5M12 12v.5",
  backpack: "M6 9a4 4 0 0 1 4-4h4a4 4 0 0 1 4 4v11H6zM9 5V3.5h6V5M9 13h6M9 13v3h6v-3",
  utensils: "M7 3v8a2 2 0 0 0 2 2v8M11 3v8a2 2 0 0 1-2 2M17 21V3c-2 1-3 4-3 8h3",
  scale: "M5 4h14a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1M8.5 10a3.5 3.5 0 0 1 7 0M12 10l1.5-2",
  more: "M5 12h.5M12 12h.5M19 12h.5",
  sparkle: "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8zM19 16l.8 2.2L22 19l-2.2.8L19 22l-.8-2.2L16 19l2.2-.8z",
  repeat: "M4 12V9a3 3 0 0 1 3-3h12M16 3l3 3l-3 3M20 12v3a3 3 0 0 1-3 3H5M8 21l-3-3l3-3",
  undo: "M9 14L4 9l5-5M4 9h10a6 6 0 0 1 0 12h-3",
  glass: "M6 3h12l-1.5 17a1 1 0 0 1-1 1h-7a1 1 0 0 1-1-1zM6.5 9h11",
  user: "M12 12a4 4 0 1 0 0-8a4 4 0 0 0 0 8M4 21c0-4 3.6-6 8-6s8 2 8 6",
  logout: "M9 4H5v16h4M14 8l4 4-4 4M18 12H9",
  calendar: "M4 6h16v15H4zM4 10h16M8 3v4M16 3v4",
  download: "M12 4v11M7 10l5 5l5-5M5 20h14",
  photo: "M4 5h16v14H4zM4 16l5-5l4 4l3-3l4 4M15 9.5v.5",
} as const;

export type IconName = keyof typeof PATHS;

export function Icon({ name, size = 22, className = "", filled }: { name: IconName; size?: number; className?: string; filled?: boolean }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill={filled ? "currentColor" : "none"}
      stroke="currentColor"
      strokeWidth={1.9}
      strokeLinecap="round"
      strokeLinejoin="round"
      className={className}
      aria-hidden
    >
      <path d={PATHS[name]} />
    </svg>
  );
}
