-- A person's starred foods with their usual portion: shown first when adding food.
CREATE TABLE favorites (
    profile_id uuid NOT NULL REFERENCES profiles ON DELETE CASCADE,
    food_id    uuid NOT NULL REFERENCES foods ON DELETE CASCADE,
    grams      numeric(7, 1) NOT NULL CHECK (grams > 0 AND grams <= 5000),
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (profile_id, food_id)
);

-- The family's own dishes: a USER food whose values per 100 g come from its ingredients. Entries keep their own
-- snapshot, so changing a dish never changes what was eaten.
CREATE TABLE dishes (
    food_id      uuid PRIMARY KEY REFERENCES foods ON DELETE CASCADE,
    ingredients  jsonb NOT NULL,
    cooked_grams numeric(7, 1),
    portion_g    numeric(7, 1) NOT NULL,
    created_by   uuid REFERENCES users ON DELETE SET NULL,
    updated_at   timestamptz NOT NULL DEFAULT now()
);
