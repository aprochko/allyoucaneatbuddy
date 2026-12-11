-- The goal questionnaire: each answer is in force from started_on until the next one (statistics per period).
CREATE TABLE goal_periods (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    profile_id       uuid NOT NULL REFERENCES profiles ON DELETE CASCADE,
    started_on       date NOT NULL,
    goal             text NOT NULL CHECK (goal IN ('MAINTAIN', 'LOSE', 'GAIN')),
    pace             text NOT NULL DEFAULT 'NORMAL' CHECK (pace IN ('SLOW', 'NORMAL', 'FAST')),
    target_weight_kg numeric(5, 1),
    -- What else matters (Focus): MORE_PROTEIN, LESS_SUGAR, ...
    focus            text[] NOT NULL DEFAULT '{}',
    note             text,
    created_by       uuid REFERENCES users ON DELETE SET NULL,
    created_at       timestamptz NOT NULL DEFAULT now(),
    UNIQUE (profile_id, started_on)
);

-- Profiles made before the questionnaire: their goal, from the day they were added.
INSERT INTO goal_periods (profile_id, started_on, goal)
SELECT id, created_at::date, goal FROM profiles;

-- Their weight as the first measurement, so weight statistics have a start.
INSERT INTO body_measurements (profile_id, measured_on, weight_kg)
SELECT id, created_at::date, weight_kg FROM profiles
ON CONFLICT (profile_id, measured_on) DO NOTHING;
