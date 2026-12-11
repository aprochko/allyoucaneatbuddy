CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- People who sign in (the family). Profiles (below) are whom food is logged for: a parent manages a child's.
CREATE TABLE users (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    login         text NOT NULL UNIQUE,
    password_hash text NOT NULL,
    display_name  text NOT NULL,
    role          text NOT NULL CHECK (role IN ('ADMIN', 'MEMBER')),
    created_at    timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE auth_tokens (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    token_hash   text NOT NULL UNIQUE,
    device       text NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    last_used_at timestamptz NOT NULL DEFAULT now(),
    expires_at   timestamptz NOT NULL
);
CREATE INDEX auth_tokens_user ON auth_tokens (user_id);

CREATE TABLE profiles (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         uuid REFERENCES users ON DELETE SET NULL,
    name            text NOT NULL,
    sex             text NOT NULL CHECK (sex IN ('MALE', 'FEMALE')),
    birth_date      date NOT NULL,
    height_cm       numeric(5, 1) NOT NULL,
    weight_kg       numeric(5, 1) NOT NULL,
    -- Physical activity level without logged workouts (docs/research.md 11.4).
    base_pal        numeric(3, 2) NOT NULL DEFAULT 1.5,
    goal            text NOT NULL DEFAULT 'MAINTAIN' CHECK (goal IN ('MAINTAIN', 'LOSE', 'GAIN')),
    -- Share of net workout kcal added to the day's target; NULL: the default for the age (11.4).
    exercise_factor numeric(3, 2),
    -- What a teen sees of their own profile (10.5).
    teen_view       text NOT NULL DEFAULT 'FULL' CHECK (teen_view IN ('FULL', 'NO_NUMBERS', 'HABITS')),
    color           text,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE body_measurements (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    profile_id  uuid NOT NULL REFERENCES profiles ON DELETE CASCADE,
    measured_on date NOT NULL,
    weight_kg   numeric(5, 1),
    height_cm   numeric(5, 1),
    waist_cm    numeric(5, 1),
    UNIQUE (profile_id, measured_on)
);

-- Nutrients per 100 g. Main values as columns, the rest (micronutrients) in `nutrients` by key, see Nutrients.java.
CREATE TABLE foods (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    source     text NOT NULL CHECK (source IN ('BLS', 'OFF', 'USDA', 'USER', 'AI')),
    source_ref text,
    name       text NOT NULL,
    locale     text NOT NULL DEFAULT 'ru',
    brand      text,
    barcode    text,
    kcal       numeric(7, 2) NOT NULL,
    protein    numeric(7, 2) NOT NULL DEFAULT 0,
    fat        numeric(7, 2) NOT NULL DEFAULT 0,
    carbs      numeric(7, 2) NOT NULL DEFAULT 0,
    sugar      numeric(7, 2),
    fiber      numeric(7, 2),
    salt       numeric(7, 3),
    nutrients  jsonb NOT NULL DEFAULT '{}',
    created_by uuid REFERENCES users ON DELETE SET NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (source, source_ref)
);
CREATE INDEX foods_name_trgm ON foods USING gin (lower(name) gin_trgm_ops);
CREATE INDEX foods_barcode ON foods (barcode) WHERE barcode IS NOT NULL;

CREATE TABLE meal_entries (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    profile_id uuid NOT NULL REFERENCES profiles ON DELETE CASCADE,
    eaten_on   date NOT NULL,
    eaten_at   timestamptz NOT NULL,
    meal       text NOT NULL CHECK (meal IN ('BREAKFAST', 'LUNCH', 'DINNER', 'SNACK')),
    source     text NOT NULL CHECK (source IN ('MANUAL', 'PHOTO', 'TEXT', 'VOICE', 'BARCODE', 'RECIPE')),
    note       text,
    created_by uuid REFERENCES users ON DELETE SET NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX meal_entries_day ON meal_entries (profile_id, eaten_on);

-- A snapshot of the food's values at the time of logging: later edits of the food do not rewrite history.
CREATE TABLE meal_items (
    id        uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    entry_id  uuid NOT NULL REFERENCES meal_entries ON DELETE CASCADE,
    position  int NOT NULL,
    food_id   uuid REFERENCES foods ON DELETE SET NULL,
    name      text NOT NULL,
    grams     numeric(7, 1) NOT NULL CHECK (grams > 0),
    kcal      numeric(8, 2) NOT NULL,
    protein   numeric(7, 2) NOT NULL,
    fat       numeric(7, 2) NOT NULL,
    carbs     numeric(7, 2) NOT NULL,
    sugar     numeric(7, 2),
    fiber     numeric(7, 2),
    salt      numeric(7, 3),
    nutrients jsonb NOT NULL DEFAULT '{}'
);
CREATE INDEX meal_items_entry ON meal_items (entry_id);
