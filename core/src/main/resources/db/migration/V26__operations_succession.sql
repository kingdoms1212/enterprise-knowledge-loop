INSERT INTO iam.permissions (code) VALUES ('MANAGE_PIPELINE') ON CONFLICT DO NOTHING;

CREATE TABLE iam.succession_items (
  event_id uuid NOT NULL,
  organization_id uuid NOT NULL,
  resource_id uuid NOT NULL,
  resource_type text NOT NULL,
  classification_level smallint,
  source_department_id uuid NOT NULL,
  successor_department_id uuid NOT NULL,
  state text NOT NULL DEFAULT 'PENDING_REVIEW' CHECK (state IN ('PENDING_REVIEW', 'RESOLVED')),
  PRIMARY KEY (event_id, resource_id),
  FOREIGN KEY (event_id, organization_id) REFERENCES iam.org_change_events(id, organization_id),
  FOREIGN KEY (resource_id, organization_id) REFERENCES iam.secured_resources(id, organization_id),
  FOREIGN KEY (source_department_id, organization_id) REFERENCES iam.departments(id, organization_id),
  FOREIGN KEY (successor_department_id, organization_id) REFERENCES iam.departments(id, organization_id)
);
GRANT SELECT, INSERT, UPDATE ON iam.succession_items TO ekl_app;

ALTER TABLE intake.document_folders ALTER CONSTRAINT document_folders_parent_fk DEFERRABLE INITIALLY IMMEDIATE;
ALTER TABLE intake.documents ALTER CONSTRAINT documents_folder_fk DEFERRABLE INITIALLY IMMEDIATE;
