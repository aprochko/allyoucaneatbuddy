-- What a person's assistant (MCP) sees: false — only their own profile; true — the whole family, as in the app.
ALTER TABLE users ADD COLUMN mcp_family boolean NOT NULL DEFAULT false;
