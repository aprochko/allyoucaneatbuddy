-- What the AI costs, per person, day, feature and model (the admin's statistics). user_id: who asked; the zero
-- uuid for the server's own runs (hourly advice for a profile without a login). No foreign key: the numbers stay
-- when a person is removed.
CREATE TABLE ai_usage (
    day           date    NOT NULL,
    user_id       uuid    NOT NULL,
    feature       text    NOT NULL,
    model         text    NOT NULL,
    requests      integer NOT NULL DEFAULT 0,
    input_tokens  bigint  NOT NULL DEFAULT 0,
    output_tokens bigint  NOT NULL DEFAULT 0,
    cache_read    bigint  NOT NULL DEFAULT 0,
    cache_write   bigint  NOT NULL DEFAULT 0,
    off_topic     integer NOT NULL DEFAULT 0,
    PRIMARY KEY (day, user_id, feature, model)
);
