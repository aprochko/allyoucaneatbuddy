-- The app's header (whose diary: the people chips): true — the whole family; false — only the person's own diary.
ALTER TABLE users ADD COLUMN show_family boolean NOT NULL DEFAULT true;
