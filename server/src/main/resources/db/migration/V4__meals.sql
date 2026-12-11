-- Meals of a day are a profile's own list (Завтрак, Обед в школе, Полдник…), not four fixed types. meal_entries.meal
-- holds the slot's key: BREAKFAST, LUNCH, DINNER, SNACK for the standard ones (their names come from the app's
-- translations unless renamed), c<hex> for the ones a person added. A profile with no rows here has the four
-- standard ones (MealSlotRepository.DEFAULTS), so profiles need no backfill and an older image keeps working.
ALTER TABLE meal_entries DROP CONSTRAINT IF EXISTS meal_entries_meal_check;
ALTER TABLE meal_entries ADD CONSTRAINT meal_entries_meal_key CHECK (meal ~ '^[A-Za-z0-9_-]{1,40}$');

CREATE TABLE meal_slots (
    profile_id uuid NOT NULL REFERENCES profiles ON DELETE CASCADE,
    key        text NOT NULL CHECK (key ~ '^[A-Za-z0-9_-]{1,40}$'),
    name       text CHECK (char_length(name) BETWEEN 1 AND 40), -- null: the standard name of the key
    starts_at  time,                                             -- guessed for meals logged from this time on
    position   int NOT NULL,
    archived   boolean NOT NULL DEFAULT false,                   -- removed from the list, kept for old entries
    PRIMARY KEY (profile_id, key)
);

-- What the person wrote to the assistant when the entry was made from a chat (all their messages), and the photos.
ALTER TABLE meal_entries ADD COLUMN prompt text CHECK (char_length(prompt) <= 4000);

-- Meal photos (shrunk by the app to ~1280 px JPEG, ~200 KB). Uploaded with the first recognition, linked to the entry
-- when it is saved; unlinked ones older than a day are deleted.
CREATE TABLE meal_photos (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    entry_id   uuid REFERENCES meal_entries ON DELETE CASCADE,
    created_by uuid REFERENCES users ON DELETE CASCADE,
    media_type text NOT NULL,
    data       bytea NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX meal_photos_entry ON meal_photos (entry_id);
