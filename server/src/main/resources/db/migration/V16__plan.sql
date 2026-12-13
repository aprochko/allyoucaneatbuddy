-- The meal planner: planned dishes of a family, each person's portion of them, the shopping list, and what each
-- person does not eat or likes (the planner and the assistant keep to it).
ALTER TABLE profiles ADD COLUMN dislikes text NOT NULL DEFAULT '';
ALTER TABLE profiles ADD COLUMN likes text NOT NULL DEFAULT '';

-- A dish planned for one meal of one day. Values per 100 g of the finished dish; ingredients for one pot of
-- yield_grams finished dish ([{name, grams}]).
CREATE TABLE plan_items (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id   uuid NOT NULL REFERENCES families ON DELETE CASCADE,
    day         date NOT NULL,
    meal        text NOT NULL,
    name        text NOT NULL,
    kcal        numeric(7, 2) NOT NULL,
    protein     numeric(7, 2) NOT NULL,
    fat         numeric(7, 2) NOT NULL,
    carbs       numeric(7, 2) NOT NULL,
    sugar       numeric(7, 2) NOT NULL DEFAULT 0,
    fiber       numeric(7, 2) NOT NULL DEFAULT 0,
    salt        numeric(7, 3) NOT NULL DEFAULT 0,
    ingredients jsonb NOT NULL DEFAULT '[]',
    yield_grams numeric(8, 1) NOT NULL,
    note        text,
    created_by  uuid REFERENCES users ON DELETE SET NULL,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX plan_items_day ON plan_items (family_id, day);

-- Who eats a planned dish and how much; entry_id once it is in the diary.
CREATE TABLE plan_portions (
    item_id    uuid NOT NULL REFERENCES plan_items ON DELETE CASCADE,
    profile_id uuid NOT NULL REFERENCES profiles ON DELETE CASCADE,
    grams      numeric(7, 1) NOT NULL CHECK (grams > 0),
    entry_id   uuid REFERENCES meal_entries ON DELETE SET NULL,
    PRIMARY KEY (item_id, profile_id)
);

CREATE TABLE shopping_items (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id  uuid NOT NULL REFERENCES families ON DELETE CASCADE,
    name       text NOT NULL,
    grams      numeric(8, 1),
    done       boolean NOT NULL DEFAULT false,
    position   int NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX shopping_items_family ON shopping_items (family_id);

-- A week's plan takes a minute or two: it is made in the background, the app asks how it goes.
CREATE TABLE plan_jobs (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id   uuid NOT NULL REFERENCES families ON DELETE CASCADE,
    status      text NOT NULL CHECK (status IN ('RUNNING', 'DONE', 'FAILED')),
    error       text,
    comment     text,
    created_by  uuid REFERENCES users ON DELETE SET NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    finished_at timestamptz
);
CREATE INDEX plan_jobs_family ON plan_jobs (family_id, created_at DESC);
