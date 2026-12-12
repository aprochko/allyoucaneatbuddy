-- Several families on one server: people, profiles and a family's own foods belong to one family.
CREATE TABLE families (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name       text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

INSERT INTO families (name) SELECT 'Семья' WHERE EXISTS (SELECT 1 FROM users) OR EXISTS (SELECT 1 FROM profiles);

ALTER TABLE users ADD COLUMN family_id uuid REFERENCES families ON DELETE CASCADE;
-- The server's owner: chooses the AI model, sees AI usage and manages families.
ALTER TABLE users ADD COLUMN owner boolean NOT NULL DEFAULT false;
ALTER TABLE profiles ADD COLUMN family_id uuid REFERENCES families ON DELETE CASCADE;
-- NULL: the shared base (BLS, OFF, USDA, AI estimates); a family's own foods and dishes otherwise.
ALTER TABLE foods ADD COLUMN family_id uuid REFERENCES families ON DELETE CASCADE;

UPDATE users SET family_id = (SELECT id FROM families LIMIT 1);
UPDATE profiles SET family_id = (SELECT id FROM families LIMIT 1);
UPDATE foods SET family_id = (SELECT id FROM families LIMIT 1) WHERE source = 'USER';
UPDATE users SET owner = true WHERE role = 'ADMIN';

ALTER TABLE users ALTER COLUMN family_id SET NOT NULL;
ALTER TABLE profiles ALTER COLUMN family_id SET NOT NULL;
CREATE INDEX users_family ON users (family_id);
CREATE INDEX profiles_family ON profiles (family_id);
CREATE INDEX foods_family ON foods (family_id) WHERE family_id IS NOT NULL;
