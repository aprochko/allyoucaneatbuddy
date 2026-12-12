-- The hourly advice written by the AI from the day's food (tips/TipAdvisor): the latest one per profile and day.
-- basis: what it was written from (the day's items and the time of day), so an unchanged day is not asked again.
CREATE TABLE ai_tips (
    profile_id uuid NOT NULL REFERENCES profiles ON DELETE CASCADE,
    day        date NOT NULL,
    made_at    timestamptz NOT NULL DEFAULT now(),
    basis      text NOT NULL,
    shown      boolean NOT NULL,
    title      text,
    text       text,
    tone       text,
    food_id    uuid REFERENCES foods ON DELETE SET NULL,
    food_name  text,
    grams      numeric(7, 1),
    meal       text,
    PRIMARY KEY (profile_id, day)
);
