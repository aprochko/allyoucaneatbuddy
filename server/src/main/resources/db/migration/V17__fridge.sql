-- What a family has at home. qty in unit (g, ml or pcs; null: "есть", amount unknown); grams_per_unit for pieces;
-- expires is the date by which to eat it, approx when the AI guessed it rather than someone typing it.
CREATE TABLE fridge_items (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id      uuid NOT NULL REFERENCES families ON DELETE CASCADE,
    name           text NOT NULL,
    qty            numeric(9, 1),
    unit           text NOT NULL DEFAULT 'g' CHECK (unit IN ('g', 'ml', 'pcs')),
    grams_per_unit numeric(7, 1),
    expires        date,
    approx         boolean NOT NULL DEFAULT false,
    created_at     timestamptz NOT NULL DEFAULT now(),
    updated_at     timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX fridge_items_family ON fridge_items (family_id, expires);

-- "Ideas at hand": 2–3 dishes from the current fridge, made again only when the fridge changes (version is a hash
-- of its contents).
CREATE TABLE fridge_ideas (
    family_id uuid PRIMARY KEY REFERENCES families ON DELETE CASCADE,
    version   text NOT NULL,
    ideas     jsonb NOT NULL,
    made_at   timestamptz NOT NULL DEFAULT now()
);
