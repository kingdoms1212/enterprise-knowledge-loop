ALTER TABLE intake.voices
  ADD COLUMN triage_type text,
  ADD COLUMN triage_urgency text,
  ADD COLUMN triage_override_reason text,
  ADD COLUMN triaged_by uuid REFERENCES iam.users(id),
  ADD COLUMN triaged_at timestamptz;
