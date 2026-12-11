-- Glasses of water, one row per tap, so the last one can be taken back.
CREATE TABLE water_log (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    profile_id uuid NOT NULL REFERENCES profiles ON DELETE CASCADE,
    drunk_on   date NOT NULL,
    ml         int NOT NULL CHECK (ml > 0 AND ml <= 2000),
    created_by uuid REFERENCES users ON DELETE SET NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX water_log_day ON water_log (profile_id, drunk_on);
CREATE INDEX meal_items_name ON meal_items (lower(name));
