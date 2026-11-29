-- Failed local sign-in attempts per organization and employee number (R-security: brute-force protection).
-- The key is a hash so that the table does not reveal which employee numbers exist. Core LoginService decides.
CREATE TABLE iam.login_attempts (
  organization_id  uuid NOT NULL REFERENCES iam.organizations(id),
  subject_hash     bytea NOT NULL,
  failures         integer NOT NULL DEFAULT 0 CHECK (failures >= 0),
  first_failed_at  timestamptz,
  locked_until     timestamptz,
  updated_at       timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (organization_id, subject_hash)
);
GRANT SELECT, INSERT, UPDATE, DELETE ON iam.login_attempts TO ekl_app;
