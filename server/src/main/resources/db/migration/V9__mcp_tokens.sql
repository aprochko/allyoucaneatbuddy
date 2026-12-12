-- Personal tokens for assistants (MCP): ps:link, Claude and others act as the person who made the token.
CREATE TABLE mcp_tokens (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      uuid NOT NULL REFERENCES users ON DELETE CASCADE,
    token_hash   text NOT NULL UNIQUE,
    label        text NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    last_used_at timestamptz
);
CREATE INDEX mcp_tokens_user ON mcp_tokens (user_id);
