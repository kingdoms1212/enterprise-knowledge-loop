CREATE TABLE knowledge.case_draft_origins (
  case_id uuid PRIMARY KEY REFERENCES casework.cases(id),
  version_id uuid NOT NULL UNIQUE REFERENCES knowledge.knowledge_versions(id)
);
GRANT SELECT, INSERT ON knowledge.case_draft_origins TO ekl_app;
