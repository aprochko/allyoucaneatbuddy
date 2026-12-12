-- Claude's weekly review, one per profile, week and reader (a parent's and a teen's own review differ).
CREATE TABLE ai_reviews (
    profile_id uuid NOT NULL REFERENCES profiles ON DELETE CASCADE,
    week_end   date NOT NULL,
    audience   text NOT NULL,
    body       jsonb NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (profile_id, week_end, audience)
);
