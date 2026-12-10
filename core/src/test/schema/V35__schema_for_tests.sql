-- 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
-- [S064] 2026-12-10 공개 저장소용 시험 스키마
-- Schema for tests only: the result of the private migrations V1-V35 as one script (pg_dump, no comments, reference
-- rows as INSERTs). The build uses it only when db/migration is not present, so the public repository can run the
-- Core tests. It is regenerated from the migrations, never edited by hand.
SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

CREATE SCHEMA audit;

CREATE SCHEMA casework;

CREATE SCHEMA distribution;

CREATE SCHEMA eval;

CREATE SCHEMA iam;

CREATE SCHEMA ingestion;

CREATE SCHEMA intake;

CREATE SCHEMA knowledge;

CREATE SCHEMA ops;

CREATE EXTENSION IF NOT EXISTS btree_gist WITH SCHEMA public;

CREATE EXTENSION IF NOT EXISTS vector WITH SCHEMA public;

CREATE FUNCTION eval.guard_eval_run_final() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
  IF TG_OP = 'DELETE' THEN
    IF OLD.verdict <> 'PENDING' THEN
      RAISE EXCEPTION 'finalized eval run cannot be deleted' USING ERRCODE = 'insufficient_privilege';
    END IF;
    RETURN OLD;
  END IF;
  IF OLD.verdict <> 'PENDING' AND (
       NEW.verdict IS DISTINCT FROM OLD.verdict OR NEW.acl_leak_count IS DISTINCT FROM OLD.acl_leak_count OR
       NEW.security_passed IS DISTINCT FROM OLD.security_passed OR NEW.gate_criteria IS DISTINCT FROM OLD.gate_criteria OR
       NEW.metrics IS DISTINCT FROM OLD.metrics OR NEW.pipeline_version_id IS DISTINCT FROM OLD.pipeline_version_id OR
       NEW.eval_set_id IS DISTINCT FROM OLD.eval_set_id OR NEW.finished_at IS DISTINCT FROM OLD.finished_at OR
       (OLD.mlflow_run_id IS NOT NULL AND NEW.mlflow_run_id IS DISTINCT FROM OLD.mlflow_run_id)) THEN
    RAISE EXCEPTION 'eval run verdict is final' USING ERRCODE = 'check_violation';
  END IF;
  RETURN NEW;
END $$;

CREATE FUNCTION iam.allow_only_revoke() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
  IF OLD.revoked_at IS NOT NULL
     OR (to_jsonb(NEW) - 'revoked_at' - 'revoked_reason') IS DISTINCT FROM (to_jsonb(OLD) - 'revoked_at' - 'revoked_reason') THEN
    RAISE EXCEPTION 'only a single revoke is allowed on %.%', TG_TABLE_SCHEMA, TG_TABLE_NAME
      USING ERRCODE = 'insufficient_privilege';
  END IF;
  RETURN NEW;
END $$;

CREATE FUNCTION iam.reject_mutation() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
  RAISE EXCEPTION '% on %.% is not allowed (immutable/append-only)', TG_OP, TG_TABLE_SCHEMA, TG_TABLE_NAME
    USING ERRCODE = 'insufficient_privilege';
END $$;

SET default_tablespace = '';

CREATE TABLE audit.audit_events (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    occurred_at timestamp with time zone DEFAULT now() NOT NULL,
    organization_id uuid NOT NULL,
    actor_id uuid,
    actor_kind text DEFAULT 'USER'::text NOT NULL,
    action text NOT NULL,
    target_type text,
    target_resource_id uuid,
    decision text NOT NULL,
    reason_code text,
    policy_revision bigint,
    policy_epoch bigint,
    request_id uuid,
    before_meta jsonb,
    after_meta jsonb,
    actor_person_id uuid,
    actor_employment_id uuid,
    actor_assignment_id uuid,
    actor_service_account_id uuid,
    context_revision bigint,
    CONSTRAINT audit_events_actor_kind_check CHECK ((actor_kind = ANY (ARRAY['USER'::text, 'WORKER'::text, 'SYSTEM'::text, 'SERVICE_ACCOUNT'::text]))),
    CONSTRAINT audit_events_decision_check CHECK ((decision = ANY (ARRAY['ALLOW'::text, 'DENY'::text, 'ERROR'::text]))),
    CONSTRAINT audit_events_service_actor_chk CHECK (((actor_kind = 'SERVICE_ACCOUNT'::text) = (actor_service_account_id IS NOT NULL)))
)
PARTITION BY RANGE (occurred_at);

SET default_table_access_method = heap;

CREATE TABLE audit.audit_events_default (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    occurred_at timestamp with time zone DEFAULT now() NOT NULL,
    organization_id uuid NOT NULL,
    actor_id uuid,
    actor_kind text DEFAULT 'USER'::text NOT NULL,
    action text NOT NULL,
    target_type text,
    target_resource_id uuid,
    decision text NOT NULL,
    reason_code text,
    policy_revision bigint,
    policy_epoch bigint,
    request_id uuid,
    before_meta jsonb,
    after_meta jsonb,
    actor_person_id uuid,
    actor_employment_id uuid,
    actor_assignment_id uuid,
    actor_service_account_id uuid,
    context_revision bigint,
    CONSTRAINT audit_events_actor_kind_check CHECK ((actor_kind = ANY (ARRAY['USER'::text, 'WORKER'::text, 'SYSTEM'::text, 'SERVICE_ACCOUNT'::text]))),
    CONSTRAINT audit_events_decision_check CHECK ((decision = ANY (ARRAY['ALLOW'::text, 'DENY'::text, 'ERROR'::text]))),
    CONSTRAINT audit_events_service_actor_chk CHECK (((actor_kind = 'SERVICE_ACCOUNT'::text) = (actor_service_account_id IS NOT NULL)))
);

CREATE TABLE casework.actions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    issue_id uuid NOT NULL,
    decision_id uuid NOT NULL,
    assignee_id uuid NOT NULL,
    description text NOT NULL,
    state text DEFAULT 'PLANNED'::text NOT NULL,
    done_at timestamp with time zone,
    row_version bigint DEFAULT 0 NOT NULL,
    department_task_id uuid,
    CONSTRAINT actions_state_check CHECK ((state = ANY (ARRAY['PLANNED'::text, 'IN_PROGRESS'::text, 'DONE'::text, 'CANCELLED'::text])))
);

CREATE TABLE casework.ai_analyses (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    issue_id uuid NOT NULL,
    task text NOT NULL,
    status text NOT NULL,
    output_json jsonb,
    model_version_id uuid,
    prompt_version text NOT NULL,
    pipeline_version_id uuid,
    request_id uuid NOT NULL,
    references_json jsonb,
    error_code text,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT ai_analyses_check1 CHECK (((status = 'SUCCEEDED'::text) = (output_json IS NOT NULL))),
    CONSTRAINT ai_analyses_status_check CHECK ((status = ANY (ARRAY['SUCCEEDED'::text, 'FAILED'::text]))),
    CONSTRAINT ai_analyses_task_check CHECK ((task = ANY (ARRAY['CLASSIFY'::text, 'SUMMARIZE'::text, 'ROUTE'::text, 'CASE_ASSIST'::text, 'KNOWLEDGE_DRAFT'::text])))
);

CREATE TABLE casework.issue_assignments (
    id bigint NOT NULL,
    issue_id uuid NOT NULL,
    handler_id uuid NOT NULL,
    assigned_by uuid NOT NULL,
    reason text,
    assigned_at timestamp with time zone DEFAULT now() NOT NULL
);

ALTER TABLE casework.issue_assignments ALTER COLUMN id ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME casework.case_assignments_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

CREATE TABLE casework.issue_state_transitions (
    id bigint NOT NULL,
    issue_id uuid NOT NULL,
    from_state text NOT NULL,
    to_state text NOT NULL,
    reason text,
    actor_id uuid NOT NULL,
    at timestamp with time zone DEFAULT now() NOT NULL
);

ALTER TABLE casework.issue_state_transitions ALTER COLUMN id ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME casework.case_state_transitions_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

CREATE TABLE casework.decision_opinions (
    decision_id uuid NOT NULL,
    issue_id uuid NOT NULL,
    opinion_id uuid NOT NULL,
    opinion_revision_no integer NOT NULL,
    disposition text NOT NULL,
    reason text NOT NULL,
    actor_id uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT decision_opinions_disposition_check CHECK ((disposition = ANY (ARRAY['ADOPTED'::text, 'DEFERRED'::text, 'REJECTED'::text])))
);

CREATE TABLE casework.human_decisions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    issue_id uuid NOT NULL,
    revision_no integer NOT NULL,
    supersedes_id uuid,
    analysis_id uuid,
    decision text NOT NULL,
    reason text NOT NULL,
    alternatives_json jsonb DEFAULT '[]'::jsonb NOT NULL,
    decided_by uuid NOT NULL,
    decided_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT human_decisions_revision_no_check CHECK ((revision_no > 0))
);

CREATE TABLE casework.issue_department_task_transitions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    task_id uuid NOT NULL,
    from_status text,
    to_status text NOT NULL,
    actor_id uuid NOT NULL,
    reason text,
    changed_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT case_department_task_transitions_check CHECK ((from_status IS DISTINCT FROM to_status)),
    CONSTRAINT case_department_task_transitions_check1 CHECK (((to_status <> ALL (ARRAY['RETURNED'::text, 'CANCELLED'::text])) OR (COALESCE(length(btrim(reason)), 0) > 0)))
);

CREATE TABLE casework.issue_department_tasks (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    issue_id uuid NOT NULL,
    requested_by_department_id uuid NOT NULL,
    requested_by_user_id uuid NOT NULL,
    department_id uuid NOT NULL,
    assignee_id uuid,
    task_type text NOT NULL,
    required boolean DEFAULT true NOT NULL,
    status text DEFAULT 'REQUESTED'::text NOT NULL,
    request_note text NOT NULL,
    completion_note text,
    due_at timestamp with time zone,
    requested_at timestamp with time zone DEFAULT now() NOT NULL,
    accepted_at timestamp with time zone,
    completed_at timestamp with time zone,
    returned_to_primary_at timestamp with time zone,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    row_version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT case_department_tasks_check CHECK ((department_id <> requested_by_department_id)),
    CONSTRAINT case_department_tasks_check1 CHECK (((status <> 'COMPLETED'::text) OR (COALESCE(length(btrim(completion_note)), 0) > 0))),
    CONSTRAINT case_department_tasks_check2 CHECK (((status = 'COMPLETED'::text) = (completed_at IS NOT NULL))),
    CONSTRAINT case_department_tasks_check3 CHECK (((status = 'RETURNED'::text) = (returned_to_primary_at IS NOT NULL))),
    CONSTRAINT case_department_tasks_check4 CHECK (((status <> ALL (ARRAY['ACCEPTED'::text, 'IN_PROGRESS'::text, 'COMPLETED'::text])) OR (accepted_at IS NOT NULL))),
    CONSTRAINT case_department_tasks_request_note_check CHECK ((length(btrim(request_note)) > 0)),
    CONSTRAINT case_department_tasks_status_check CHECK ((status = ANY (ARRAY['REQUESTED'::text, 'ACCEPTED'::text, 'IN_PROGRESS'::text, 'COMPLETED'::text, 'RETURNED'::text, 'CANCELLED'::text]))),
    CONSTRAINT case_department_tasks_task_type_check CHECK ((task_type = ANY (ARRAY['CONSULT'::text, 'WORK'::text, 'REVIEW'::text])))
);

CREATE TABLE casework.issue_id_map (
    voice_id uuid NOT NULL,
    issue_id uuid NOT NULL,
    merged boolean NOT NULL,
    mapped_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE casework.issue_links (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    from_issue_id uuid NOT NULL,
    to_issue_id uuid NOT NULL,
    link_type text NOT NULL,
    note text,
    created_by uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    removed_by uuid,
    removed_at timestamp with time zone,
    removed_reason text,
    CONSTRAINT issue_links_link_type_check CHECK ((link_type = ANY (ARRAY['DUPLICATE_OF'::text, 'RELATES_TO'::text, 'BLOCKS'::text, 'CAUSED_BY'::text]))),
    CONSTRAINT issue_links_not_self_chk CHECK ((from_issue_id <> to_issue_id)),
    CONSTRAINT issue_links_note_check CHECK (((note IS NULL) OR (length(btrim(note)) > 0))),
    CONSTRAINT issue_links_removed_chk CHECK ((((removed_at IS NULL) = (removed_by IS NULL)) AND ((removed_at IS NULL) = (removed_reason IS NULL))))
);

CREATE TABLE casework.issue_references (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    issue_id uuid NOT NULL,
    department_task_id uuid,
    reference_type text NOT NULL,
    document_version_id uuid,
    knowledge_version_id uuid,
    selection_origin text NOT NULL,
    usage_type text NOT NULL,
    reason text,
    added_by uuid NOT NULL,
    added_at timestamp with time zone DEFAULT now() NOT NULL,
    policy_hash_at_use bytea NOT NULL,
    CONSTRAINT case_references_check CHECK ((num_nonnulls(document_version_id, knowledge_version_id) = 1)),
    CONSTRAINT case_references_check1 CHECK (((reference_type = 'DOCUMENT_VERSION'::text) = (document_version_id IS NOT NULL))),
    CONSTRAINT case_references_check2 CHECK (((reference_type = 'KNOWLEDGE_VERSION'::text) = (knowledge_version_id IS NOT NULL))),
    CONSTRAINT case_references_check3 CHECK (((usage_type <> 'APPLIED'::text) OR (COALESCE(length(btrim(reason)), 0) > 0))),
    CONSTRAINT case_references_policy_hash_at_use_check CHECK ((octet_length(policy_hash_at_use) = 32)),
    CONSTRAINT case_references_reference_type_check CHECK ((reference_type = ANY (ARRAY['DOCUMENT_VERSION'::text, 'KNOWLEDGE_VERSION'::text]))),
    CONSTRAINT case_references_selection_origin_check CHECK ((selection_origin = ANY (ARRAY['AI_RECOMMENDED'::text, 'USER_SELECTED'::text]))),
    CONSTRAINT case_references_usage_type_check CHECK ((usage_type = ANY (ARRAY['VIEWED'::text, 'REFERENCED'::text, 'APPLIED'::text])))
);

CREATE TABLE casework.issues (
    id uuid NOT NULL,
    resource_type text DEFAULT 'ISSUE'::text NOT NULL,
    title text NOT NULL,
    state text DEFAULT 'RECEIVED'::text NOT NULL,
    handler_id uuid,
    department_id uuid,
    type_final text,
    urgency_final text,
    current_decision_id uuid,
    opinion_skip_reason text,
    closed_reason text,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    row_version bigint DEFAULT 0 NOT NULL,
    product_code text,
    organization_id uuid NOT NULL,
    close_type text,
    close_note text,
    knowledge_requested boolean DEFAULT false NOT NULL,
    knowledge_requested_by uuid,
    knowledge_requested_at timestamp with time zone,
    triage_override_reason text,
    issue_no bigint NOT NULL,
    kind text,
    channel text,
    connector_id uuid,
    external_id text,
    dedup_key bytea,
    dataset_id uuid,
    customer_id uuid,
    received_department_id uuid,
    received_at timestamp with time zone,
    urgency_hint text,
    raw_classification smallint,
    raw_blob_key text,
    clean_text text,
    clean_title text,
    pii_status text,
    cleaning_config text,
    triaged_by uuid,
    triaged_at timestamp with time zone,
    created_by uuid,
    CONSTRAINT cases_check CHECK (((state = 'CLOSED'::text) = (closed_reason IS NOT NULL))),
    CONSTRAINT cases_close_note_chk CHECK (((close_type IS DISTINCT FROM 'NO_REPLY_NEEDED'::text) OR (COALESCE(length(btrim(close_note)), 0) > 0))),
    CONSTRAINT cases_close_type_check CHECK ((close_type = ANY (ARRAY['AI_REFERENCE'::text, 'RESOLVED'::text, 'NO_REPLY_NEEDED'::text]))),
    CONSTRAINT cases_close_type_chk CHECK (((close_type IS NOT NULL) = (NOT (closed_reason IS DISTINCT FROM 'COMPLETED'::text)))),
    CONSTRAINT cases_closed_reason_check CHECK ((closed_reason = ANY (ARRAY['COMPLETED'::text, 'CANCELLED'::text, 'DUPLICATE'::text]))),
    CONSTRAINT cases_knowledge_requested_chk CHECK ((knowledge_requested = ((knowledge_requested_by IS NOT NULL) AND (knowledge_requested_at IS NOT NULL)))),
    CONSTRAINT cases_triage_override_reason_chk CHECK (((triage_override_reason IS NULL) OR (length(btrim(triage_override_reason)) > 0))),
    CONSTRAINT issues_clean_text_chk CHECK (((pii_status = 'CLEANED'::text) = (clean_text IS NOT NULL))),
    CONSTRAINT issues_kind_check CHECK (((kind IS NULL) OR (kind = ANY (ARRAY['EXTERNAL_VOC'::text, 'INTERNAL_PROPOSAL'::text])))),
    CONSTRAINT issues_pii_status_check CHECK (((pii_status IS NULL) OR (pii_status = ANY (ARRAY['PENDING'::text, 'CLEANED'::text, 'REVIEW_REQUIRED'::text, 'FAILED'::text])))),
    CONSTRAINT issues_pre_triage_owner_chk CHECK (((state <> ALL (ARRAY['RECEIVED'::text, 'CLEANING'::text, 'QUARANTINED'::text, 'ANALYZED'::text, 'ANALYSIS_FAILED'::text])) OR ((department_id IS NULL) AND (handler_id IS NULL)))),
    CONSTRAINT issues_quarantine_pii_chk CHECK (((state <> 'QUARANTINED'::text) OR (pii_status = ANY (ARRAY['REVIEW_REQUIRED'::text, 'FAILED'::text])))),
    CONSTRAINT issues_raw_classification_check CHECK (((raw_classification >= 0) AND (raw_classification <= 3))),
    CONSTRAINT issues_requires_clean_chk CHECK (((state = ANY (ARRAY['RECEIVED'::text, 'CLEANING'::text, 'QUARANTINED'::text])) OR (pii_status IS NULL) OR (pii_status = 'CLEANED'::text))),
    CONSTRAINT issues_resource_type_check CHECK ((resource_type = 'ISSUE'::text)),
    CONSTRAINT issues_state_check CHECK ((state = ANY (ARRAY['RECEIVED'::text, 'CLEANING'::text, 'QUARANTINED'::text, 'ANALYZED'::text, 'ANALYSIS_FAILED'::text, 'OPEN'::text, 'COLLECTING_OPINIONS'::text, 'DECIDED'::text, 'IN_ACTION'::text, 'CLOSED'::text]))),
    CONSTRAINT issues_title_nonblank_chk CHECK ((length(btrim(title)) > 0)),
    CONSTRAINT issues_triage_owner_chk CHECK (((state = ANY (ARRAY['OPEN'::text, 'COLLECTING_OPINIONS'::text, 'DECIDED'::text, 'IN_ACTION'::text])) <= ((department_id IS NOT NULL) AND (handler_id IS NOT NULL)))),
    CONSTRAINT issues_triaged_chk CHECK (((triaged_at IS NULL) = (triaged_by IS NULL))),
    CONSTRAINT issues_urgency_hint_nonblank_chk CHECK (((urgency_hint IS NULL) OR (length(btrim(urgency_hint)) > 0)))
);

ALTER TABLE casework.issues ALTER COLUMN issue_no ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME casework.issues_issue_no_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

CREATE TABLE casework.knowledge_candidate_issues (
    candidate_id uuid NOT NULL,
    issue_id uuid NOT NULL
);

CREATE TABLE casework.knowledge_candidates (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    signal text NOT NULL,
    department_id uuid NOT NULL,
    knowledge_version_id uuid,
    status text DEFAULT 'OPEN'::text NOT NULL,
    promoted_issue_id uuid,
    dismissed_reason text,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    row_version bigint DEFAULT 0 NOT NULL,
    dedup_key text NOT NULL,
    promoted_version_id uuid,
    CONSTRAINT knowledge_candidates_check1 CHECK (((status <> 'DISMISSED'::text) OR (dismissed_reason IS NOT NULL))),
    CONSTRAINT knowledge_candidates_check2 CHECK (((signal <> 'IMPROVEMENT_FEEDBACK'::text) OR (knowledge_version_id IS NOT NULL))),
    CONSTRAINT knowledge_candidates_dedup_key_chk CHECK ((length(btrim(dedup_key)) > 0)),
    CONSTRAINT knowledge_candidates_improvement_target_chk CHECK (((signal <> 'IMPROVEMENT_FEEDBACK'::text) OR (promoted_issue_id IS NULL))),
    CONSTRAINT knowledge_candidates_promoted_target_chk CHECK (((status <> 'PROMOTED'::text) OR (promoted_issue_id IS NOT NULL) OR (promoted_version_id IS NOT NULL))),
    CONSTRAINT knowledge_candidates_signal_check CHECK ((signal = ANY (ARRAY['NO_EVIDENCE_REPEAT'::text, 'IMPROVEMENT_FEEDBACK'::text, 'MULTI_DEPT'::text]))),
    CONSTRAINT knowledge_candidates_status_check CHECK ((status = ANY (ARRAY['OPEN'::text, 'PROMOTED'::text, 'DISMISSED'::text])))
);

CREATE TABLE casework.opinion_revisions (
    opinion_id uuid NOT NULL,
    revision_no integer NOT NULL,
    author_id uuid NOT NULL,
    stance text NOT NULL,
    body text NOT NULL,
    evidence_refs jsonb DEFAULT '[]'::jsonb NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT opinion_revisions_revision_no_check CHECK ((revision_no > 0)),
    CONSTRAINT opinion_revisions_stance_check CHECK ((stance = ANY (ARRAY['SUPPORT'::text, 'OPPOSE'::text, 'HOLD'::text])))
);

CREATE TABLE casework.opinions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    issue_id uuid NOT NULL,
    author_id uuid NOT NULL,
    department_id uuid NOT NULL,
    stance text NOT NULL,
    current_revision_no integer DEFAULT 1 NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    row_version bigint DEFAULT 0 NOT NULL,
    department_task_id uuid,
    CONSTRAINT opinions_stance_check CHECK ((stance = ANY (ARRAY['SUPPORT'::text, 'OPPOSE'::text, 'HOLD'::text])))
);

CREATE TABLE casework.outcome_evidence (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    outcome_id uuid NOT NULL,
    evidence_type text NOT NULL,
    document_version_id uuid,
    issue_id uuid,
    observation text,
    observed_at timestamp with time zone NOT NULL,
    recorded_by uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT outcome_evidence_check CHECK ((num_nonnulls(document_version_id, issue_id, observation) >= 1)),
    CONSTRAINT outcome_evidence_evidence_type_check CHECK ((evidence_type = ANY (ARRAY['BEFORE'::text, 'AFTER'::text])))
);

CREATE TABLE casework.outcomes (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    issue_id uuid NOT NULL,
    decision_id uuid NOT NULL,
    result text NOT NULL,
    summary text NOT NULL,
    applicability text,
    limitations text,
    state text DEFAULT 'DRAFT'::text NOT NULL,
    verified_by uuid,
    verified_at timestamp with time zone,
    evidence_revision_hash bytea,
    row_version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT outcomes_check CHECK (((state = 'VERIFIED'::text) = ((verified_by IS NOT NULL) AND (verified_at IS NOT NULL) AND (evidence_revision_hash IS NOT NULL)))),
    CONSTRAINT outcomes_no_action_applicability_chk CHECK (((result <> 'NO_ACTION'::text) OR (state <> 'VERIFIED'::text) OR (NULLIF(btrim(applicability), ''::text) IS NOT NULL))),
    CONSTRAINT outcomes_result_check CHECK ((result = ANY (ARRAY['SUCCESS'::text, 'PARTIAL'::text, 'FAIL'::text, 'NO_ACTION'::text]))),
    CONSTRAINT outcomes_state_check CHECK ((state = ANY (ARRAY['DRAFT'::text, 'VERIFIED'::text, 'INVALIDATED'::text])))
);

CREATE TABLE distribution.distribution_deliveries (
    distribution_id uuid NOT NULL,
    user_id uuid NOT NULL,
    department_id uuid NOT NULL,
    state text DEFAULT 'PENDING'::text NOT NULL,
    attempts integer DEFAULT 0 NOT NULL,
    last_error text,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    row_version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT distribution_deliveries_attempts_check CHECK ((attempts >= 0)),
    CONSTRAINT distribution_deliveries_check CHECK (((state = 'PENDING'::text) OR (attempts > 0))),
    CONSTRAINT distribution_deliveries_check1 CHECK (((state <> 'FAILED'::text) OR (last_error IS NOT NULL))),
    CONSTRAINT distribution_deliveries_state_check CHECK ((state = ANY (ARRAY['PENDING'::text, 'DELIVERED'::text, 'FAILED'::text])))
);

CREATE TABLE distribution.distribution_resolution_departments (
    distribution_id uuid NOT NULL,
    department_id uuid NOT NULL,
    target_users integer NOT NULL,
    readable_users integer NOT NULL,
    out_of_scope_users integer NOT NULL,
    clearance_denied_users integer NOT NULL,
    CONSTRAINT distribution_resolution_department_clearance_denied_users_check CHECK ((clearance_denied_users >= 0)),
    CONSTRAINT distribution_resolution_departments_check CHECK ((((readable_users + out_of_scope_users) + clearance_denied_users) <= target_users)),
    CONSTRAINT distribution_resolution_departments_out_of_scope_users_check CHECK ((out_of_scope_users >= 0)),
    CONSTRAINT distribution_resolution_departments_readable_users_check CHECK ((readable_users >= 0)),
    CONSTRAINT distribution_resolution_departments_target_users_check CHECK ((target_users >= 0))
);

CREATE TABLE distribution.distribution_resolutions (
    distribution_id uuid NOT NULL,
    org_revision text NOT NULL,
    target_users integer NOT NULL,
    readable_users integer NOT NULL,
    out_of_scope_users integer NOT NULL,
    clearance_denied_users integer NOT NULL,
    resolved_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT distribution_resolutions_check CHECK ((((readable_users + out_of_scope_users) + clearance_denied_users) <= target_users)),
    CONSTRAINT distribution_resolutions_clearance_denied_users_check CHECK ((clearance_denied_users >= 0)),
    CONSTRAINT distribution_resolutions_out_of_scope_users_check CHECK ((out_of_scope_users >= 0)),
    CONSTRAINT distribution_resolutions_readable_users_check CHECK ((readable_users >= 0)),
    CONSTRAINT distribution_resolutions_target_users_check CHECK ((target_users >= 0))
);

CREATE TABLE distribution.distribution_state_transitions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    distribution_id uuid NOT NULL,
    from_state text,
    to_state text NOT NULL,
    actor_id uuid,
    at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT distribution_state_transitions_check CHECK ((from_state IS DISTINCT FROM to_state))
);

CREATE TABLE distribution.distribution_targets (
    distribution_id uuid NOT NULL,
    department_id uuid NOT NULL,
    include_descendants boolean DEFAULT false NOT NULL,
    excluded boolean DEFAULT false NOT NULL,
    version_id uuid NOT NULL,
    active boolean DEFAULT true NOT NULL
);

CREATE TABLE distribution.distributions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    version_id uuid NOT NULL,
    created_by uuid NOT NULL,
    state text DEFAULT 'PLANNED'::text NOT NULL,
    acknowledgement_required boolean DEFAULT false NOT NULL,
    message text,
    idempotency_key text NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    row_version bigint DEFAULT 0 NOT NULL,
    trigger text DEFAULT 'MANUAL'::text NOT NULL,
    approved_by uuid,
    reason text,
    audience_policy text,
    policy_change_id uuid,
    supersedes_distribution_id uuid,
    state_changed_at timestamp with time zone DEFAULT now() NOT NULL,
    queued_at timestamp with time zone,
    delivered_at timestamp with time zone,
    CONSTRAINT distributions_approved_chk CHECK (((state = ANY (ARRAY['PLANNED'::text, 'CANCELLED'::text])) OR (approved_by IS NOT NULL))),
    CONSTRAINT distributions_audience_policy_check CHECK ((audience_policy = ANY (ARRAY['READABLE_ONLY'::text, 'EXPAND'::text]))),
    CONSTRAINT distributions_policy_change_expand_chk CHECK (((policy_change_id IS NULL) OR (audience_policy = 'EXPAND'::text))),
    CONSTRAINT distributions_state_check CHECK ((state = ANY (ARRAY['PLANNED'::text, 'QUEUED'::text, 'DELIVERED'::text, 'PARTIAL_FAILED'::text, 'FAILED'::text, 'WITHDRAWN'::text, 'SUPERSEDED'::text, 'CANCELLED'::text]))),
    CONSTRAINT distributions_supersedes_self_chk CHECK ((supersedes_distribution_id IS DISTINCT FROM id)),
    CONSTRAINT distributions_trigger_check CHECK ((trigger = ANY (ARRAY['AUTO_ON_READY'::text, 'MANUAL'::text])))
);

CREATE TABLE distribution.receipt_bases (
    distribution_id uuid NOT NULL,
    user_id uuid NOT NULL,
    assignment_id uuid NOT NULL,
    department_id uuid NOT NULL,
    assignment_type text NOT NULL,
    recorded_at timestamp with time zone DEFAULT now() NOT NULL,
    revoked_at timestamp with time zone,
    revoked_reason text,
    CONSTRAINT receipt_bases_assignment_type_check CHECK ((assignment_type = ANY (ARRAY['PRIMARY'::text, 'CONCURRENT'::text]))),
    CONSTRAINT receipt_bases_check CHECK (((revoked_at IS NULL) = (revoked_reason IS NULL)))
);

CREATE TABLE distribution.receipts (
    distribution_id uuid NOT NULL,
    user_id uuid NOT NULL,
    department_id uuid NOT NULL,
    delivered_at timestamp with time zone DEFAULT now() NOT NULL,
    opened_at timestamp with time zone,
    acknowledged_at timestamp with time zone,
    version_id uuid NOT NULL,
    CONSTRAINT receipts_check CHECK (((opened_at IS NULL) OR (opened_at >= delivered_at))),
    CONSTRAINT receipts_check1 CHECK (((acknowledged_at IS NULL) OR (acknowledged_at >= delivered_at)))
);

CREATE TABLE eval.eval_item_sources (
    eval_item_id uuid NOT NULL,
    feedback_id uuid NOT NULL,
    approved_by uuid NOT NULL,
    approved_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE eval.eval_items (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    eval_set_id uuid NOT NULL,
    group_key text NOT NULL,
    question text NOT NULL,
    access_subject uuid NOT NULL,
    expected_sources jsonb NOT NULL,
    forbidden_sources jsonb DEFAULT '[]'::jsonb NOT NULL,
    expected_status text,
    reviewed_by uuid NOT NULL,
    attack_canary text,
    CONSTRAINT eval_items_attack_canary_check CHECK (((attack_canary IS NULL) OR ((length(attack_canary) >= 2) AND (length(attack_canary) <= 200))))
);

CREATE TABLE eval.eval_runs (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    eval_set_id uuid NOT NULL,
    pipeline_version_id uuid NOT NULL,
    environment_json jsonb NOT NULL,
    metrics jsonb,
    acl_leak_count integer,
    started_by uuid NOT NULL,
    started_at timestamp with time zone DEFAULT now() NOT NULL,
    finished_at timestamp with time zone,
    verdict text DEFAULT 'PENDING'::text NOT NULL,
    gate_criteria jsonb,
    mlflow_run_id text,
    security_passed boolean,
    CONSTRAINT eval_runs_final_chk CHECK (((verdict = 'PENDING'::text) OR (finished_at IS NOT NULL))),
    CONSTRAINT eval_runs_pass_chk CHECK (((verdict <> 'PASS'::text) OR ((acl_leak_count = 0) AND security_passed AND (gate_criteria IS NOT NULL) AND (finished_at IS NOT NULL)))),
    CONSTRAINT eval_runs_verdict_check CHECK ((verdict = ANY (ARRAY['PENDING'::text, 'PASS'::text, 'FAIL'::text])))
);

CREATE TABLE eval.eval_sets (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    task text NOT NULL,
    split text NOT NULL,
    version integer NOT NULL,
    fixtures_hash bytea NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT eval_sets_split_check CHECK ((split = ANY (ARRAY['DEV'::text, 'HOLDOUT'::text]))),
    CONSTRAINT eval_sets_task_check CHECK ((task = ANY (ARRAY['RETRIEVAL'::text, 'ANSWER'::text, 'ACL_LEAK'::text, 'CLASSIFY'::text, 'INJECTION'::text, 'RAG_POISONING'::text, 'OUTPUT_EXFIL'::text])))
);

CREATE TABLE iam.account_credentials (
    account_id uuid NOT NULL,
    credential_type text NOT NULL,
    password_hash text,
    password_changed_at timestamp with time zone,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    row_version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT account_credentials_check CHECK (((credential_type = 'LOCAL_PASSWORD'::text) = (password_hash IS NOT NULL))),
    CONSTRAINT account_credentials_credential_type_check CHECK ((credential_type = ANY (ARRAY['LOCAL_PASSWORD'::text, 'EXTERNAL'::text]))),
    CONSTRAINT account_credentials_password_hash_check CHECK (((password_hash IS NULL) OR (password_hash !~ '^\s*$'::text)))
);

CREATE TABLE iam.aces (
    acl_id uuid NOT NULL,
    principal_id uuid NOT NULL,
    action text NOT NULL,
    effect text NOT NULL,
    valid_from timestamp with time zone NOT NULL,
    expires_at timestamp with time zone,
    created_by uuid NOT NULL,
    emergency_grant_id uuid,
    CONSTRAINT aces_check CHECK (((expires_at IS NULL) OR (expires_at > valid_from))),
    CONSTRAINT aces_effect_check CHECK ((effect = ANY (ARRAY['ALLOW'::text, 'DENY'::text]))),
    CONSTRAINT aces_emergency_read_only_chk CHECK (((emergency_grant_id IS NULL) OR ((action = 'READ'::text) AND (effect = 'ALLOW'::text) AND (expires_at IS NOT NULL))))
);

CREATE TABLE iam.acls (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    canonical_hash bytea NOT NULL,
    canonical_json jsonb NOT NULL,
    policy_version integer NOT NULL,
    created_by uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT acls_canonical_hash_check CHECK ((octet_length(canonical_hash) = 32))
);

CREATE TABLE iam.assignment_scope_grants (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    assignment_id uuid NOT NULL,
    organization_id uuid NOT NULL,
    dimension text NOT NULL,
    department_id uuid,
    customer_id uuid,
    project_id uuid,
    status text DEFAULT 'ACTIVE'::text NOT NULL,
    valid_from timestamp with time zone DEFAULT now() NOT NULL,
    valid_to timestamp with time zone,
    granted_by uuid,
    policy_change_id uuid,
    CONSTRAINT assignment_scope_grants_check CHECK (((dimension = 'DEPARTMENT'::text) = (department_id IS NOT NULL))),
    CONSTRAINT assignment_scope_grants_check1 CHECK (((dimension = 'CUSTOMER'::text) = (customer_id IS NOT NULL))),
    CONSTRAINT assignment_scope_grants_check2 CHECK (((dimension = 'PROJECT'::text) = (project_id IS NOT NULL))),
    CONSTRAINT assignment_scope_grants_check3 CHECK ((num_nonnulls(department_id, customer_id, project_id) = 1)),
    CONSTRAINT assignment_scope_grants_check4 CHECK (((valid_to IS NULL) OR (valid_to > valid_from))),
    CONSTRAINT assignment_scope_grants_dimension_check CHECK ((dimension = ANY (ARRAY['DEPARTMENT'::text, 'CUSTOMER'::text, 'PROJECT'::text]))),
    CONSTRAINT assignment_scope_grants_status_check CHECK ((status = ANY (ARRAY['PENDING_APPROVAL'::text, 'ACTIVE'::text, 'REVOKED'::text])))
);

CREATE TABLE iam.assignments (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    employment_id uuid NOT NULL,
    organization_id uuid NOT NULL,
    department_id uuid NOT NULL,
    assignment_type text NOT NULL,
    status text DEFAULT 'ACTIVE'::text NOT NULL,
    valid_from timestamp with time zone DEFAULT now() NOT NULL,
    valid_to timestamp with time zone,
    row_version bigint DEFAULT 0 NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT assignments_assignment_type_check CHECK ((assignment_type = ANY (ARRAY['PRIMARY'::text, 'CONCURRENT'::text]))),
    CONSTRAINT assignments_check CHECK (((valid_to IS NULL) OR (valid_to > valid_from))),
    CONSTRAINT assignments_check1 CHECK (((status <> 'ENDED'::text) OR (valid_to IS NOT NULL))),
    CONSTRAINT assignments_status_check CHECK ((status = ANY (ARRAY['PENDING_APPROVAL'::text, 'ACTIVE'::text, 'ENDED'::text])))
);

CREATE TABLE iam.customers (
    id uuid NOT NULL,
    resource_type text DEFAULT 'CUSTOMER'::text NOT NULL,
    organization_id uuid NOT NULL,
    code text NOT NULL,
    name text NOT NULL,
    CONSTRAINT customers_resource_type_check CHECK ((resource_type = 'CUSTOMER'::text))
);

CREATE TABLE iam.department_successions (
    event_id uuid NOT NULL,
    organization_id uuid NOT NULL,
    from_department_id uuid NOT NULL,
    to_department_id uuid NOT NULL,
    is_primary boolean DEFAULT true NOT NULL,
    designation text DEFAULT 'EXPLICIT'::text NOT NULL,
    created_by uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT department_successions_check CHECK ((from_department_id <> to_department_id)),
    CONSTRAINT department_successions_designation_check CHECK ((designation = ANY (ARRAY['EXPLICIT'::text, 'DEFAULT_PARENT'::text])))
);

CREATE TABLE iam.departments (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    name text NOT NULL,
    parent_id uuid,
    active boolean DEFAULT true NOT NULL,
    external_key text,
    valid_from timestamp with time zone DEFAULT now() NOT NULL,
    valid_to timestamp with time zone,
    CONSTRAINT departments_check CHECK (((parent_id IS NULL) OR (parent_id <> id))),
    CONSTRAINT departments_inactive_end_chk CHECK ((active OR (valid_to IS NOT NULL))),
    CONSTRAINT departments_validity_chk CHECK (((valid_to IS NULL) OR (valid_to > valid_from)))
);

CREATE TABLE iam.emergency_access_grants (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    resource_id uuid NOT NULL,
    requester_id uuid NOT NULL,
    reason text NOT NULL,
    requested_minutes integer DEFAULT 240 NOT NULL,
    state text DEFAULT 'REQUESTED'::text NOT NULL,
    decided_by uuid,
    decided_at timestamp with time zone,
    decision_reason text,
    valid_from timestamp with time zone,
    expires_at timestamp with time zone,
    revoked_by uuid,
    revoked_at timestamp with time zone,
    revoke_reason text,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    row_version integer DEFAULT 0 NOT NULL,
    CONSTRAINT emergency_access_grants_reason_check CHECK ((length(btrim(reason)) > 0)),
    CONSTRAINT emergency_access_grants_requested_minutes_check CHECK (((requested_minutes >= 1) AND (requested_minutes <= 1440))),
    CONSTRAINT emergency_access_grants_state_check CHECK ((state = ANY (ARRAY['REQUESTED'::text, 'APPROVED'::text, 'REJECTED'::text, 'REVOKED'::text, 'CANCELLED'::text]))),
    CONSTRAINT emergency_decision_chk CHECK (((state = ANY (ARRAY['APPROVED'::text, 'REJECTED'::text, 'REVOKED'::text])) = ((decided_by IS NOT NULL) AND (decided_at IS NOT NULL)))),
    CONSTRAINT emergency_not_self_decision CHECK (((decided_by IS NULL) OR (decided_by <> requester_id))),
    CONSTRAINT emergency_reject_reason_chk CHECK (((state <> 'REJECTED'::text) OR (COALESCE(length(btrim(decision_reason)), 0) > 0))),
    CONSTRAINT emergency_revoke_chk CHECK (((state = 'REVOKED'::text) = ((revoked_by IS NOT NULL) AND (revoked_at IS NOT NULL) AND (COALESCE(length(btrim(revoke_reason)), 0) > 0)))),
    CONSTRAINT emergency_window_chk CHECK (((state = ANY (ARRAY['APPROVED'::text, 'REVOKED'::text])) = ((valid_from IS NOT NULL) AND (expires_at IS NOT NULL)))),
    CONSTRAINT emergency_window_len_chk CHECK (((expires_at IS NULL) OR ((expires_at > valid_from) AND (expires_at <= (valid_from + make_interval(mins => requested_minutes))))))
);

CREATE TABLE iam.employments (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    person_id uuid NOT NULL,
    organization_id uuid NOT NULL,
    employee_no text NOT NULL,
    status text DEFAULT 'ACTIVE'::text NOT NULL,
    clearance_level smallint,
    valid_from timestamp with time zone DEFAULT now() NOT NULL,
    valid_to timestamp with time zone,
    row_version bigint DEFAULT 0 NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT employments_check CHECK (((valid_to IS NULL) OR (valid_to > valid_from))),
    CONSTRAINT employments_check1 CHECK (((status <> 'TERMINATED'::text) OR (valid_to IS NOT NULL))),
    CONSTRAINT employments_clearance_level_check CHECK (((clearance_level >= 0) AND (clearance_level <= 3))),
    CONSTRAINT employments_employee_no_check CHECK (((employee_no = btrim(employee_no)) AND (employee_no <> ''::text))),
    CONSTRAINT employments_status_check CHECK ((status = ANY (ARRAY['ACTIVE'::text, 'SUSPENDED'::text, 'TERMINATED'::text])))
);

CREATE TABLE iam.external_identities (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    provider_id text NOT NULL,
    issuer text NOT NULL,
    subject text NOT NULL,
    account_id uuid NOT NULL,
    verified_at timestamp with time zone NOT NULL,
    verified_by uuid,
    disabled_at timestamp with time zone,
    created_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE iam.group_memberships (
    assignment_id uuid NOT NULL,
    organization_id uuid NOT NULL,
    group_id uuid NOT NULL,
    valid_from timestamp with time zone DEFAULT now() NOT NULL,
    valid_to timestamp with time zone,
    CONSTRAINT group_memberships_check CHECK (((valid_to IS NULL) OR (valid_to > valid_from)))
);

CREATE TABLE iam.groups (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    name text NOT NULL,
    group_type text NOT NULL,
    CONSTRAINT groups_group_type_check CHECK ((group_type = ANY (ARRAY['TEAM'::text, 'CUSTOMER_TEAM'::text, 'PROJECT_TEAM'::text, 'AD_HOC'::text])))
);

CREATE TABLE iam.http_sessions (
    primary_id character(36) NOT NULL,
    session_id character(36) NOT NULL,
    creation_time bigint NOT NULL,
    last_access_time bigint NOT NULL,
    max_inactive_interval integer NOT NULL,
    expiry_time bigint NOT NULL,
    principal_name character varying(100)
);

CREATE TABLE iam.http_sessions_attributes (
    session_primary_id character(36) NOT NULL,
    attribute_name character varying(200) NOT NULL,
    attribute_bytes bytea NOT NULL
);

CREATE TABLE iam.login_attempts (
    organization_id uuid NOT NULL,
    subject_hash bytea NOT NULL,
    failures integer DEFAULT 0 NOT NULL,
    first_failed_at timestamp with time zone,
    locked_until timestamp with time zone,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT login_attempts_failures_check CHECK ((failures >= 0))
);

CREATE TABLE iam.memberships (
    user_id uuid NOT NULL,
    principal_id uuid NOT NULL,
    valid_from timestamp with time zone DEFAULT now() NOT NULL,
    expires_at timestamp with time zone,
    CONSTRAINT memberships_check CHECK (((expires_at IS NULL) OR (expires_at > valid_from)))
);

CREATE TABLE iam.no_reader_alerts (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    resource_id uuid NOT NULL,
    detected_by text NOT NULL,
    source_event_id uuid,
    detected_at timestamp with time zone DEFAULT now() NOT NULL,
    state text DEFAULT 'OPEN'::text NOT NULL,
    resolution text,
    resolved_by uuid,
    resolved_at timestamp with time zone,
    note text,
    CONSTRAINT no_reader_alerts_detected_by_check CHECK ((detected_by = ANY (ARRAY['ACL_CHANGE'::text, 'ORG_CHANGE'::text, 'DAILY_CHECK'::text]))),
    CONSTRAINT no_reader_alerts_resolution_check CHECK ((resolution = ANY (ARRAY['SUCCESSION'::text, 'POLICY_CHANGE'::text, 'RETIRED'::text, 'READERS_RESTORED'::text]))),
    CONSTRAINT no_reader_alerts_state_check CHECK ((state = ANY (ARRAY['OPEN'::text, 'RESOLVED'::text]))),
    CONSTRAINT no_reader_resolved_chk CHECK (((state = 'RESOLVED'::text) = ((resolution IS NOT NULL) AND (resolved_at IS NOT NULL)))),
    CONSTRAINT no_reader_resolver_chk CHECK (((state = 'OPEN'::text) OR (resolution = 'READERS_RESTORED'::text) OR (resolved_by IS NOT NULL)))
);

CREATE TABLE iam.org_change_approvals (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    event_id uuid NOT NULL,
    organization_id uuid NOT NULL,
    approver_id uuid NOT NULL,
    approval_kind text NOT NULL,
    comment text,
    decided_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT org_change_approvals_approval_kind_check CHECK ((approval_kind = ANY (ARRAY['SOURCE_OWNER'::text, 'POLICY'::text])))
);

CREATE TABLE iam.org_change_events (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    sync_run_id uuid,
    change_type text NOT NULL,
    department_id uuid,
    change_payload jsonb DEFAULT '{}'::jsonb NOT NULL,
    effective_at timestamp with time zone NOT NULL,
    status text DEFAULT 'DRAFT'::text NOT NULL,
    impact_json jsonb,
    requested_by uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    status_changed_by uuid,
    status_changed_at timestamp with time zone,
    applied_at timestamp with time zone,
    row_version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT org_change_events_change_payload_check CHECK ((jsonb_typeof(change_payload) = 'object'::text)),
    CONSTRAINT org_change_events_change_type_check CHECK ((change_type = ANY (ARRAY['CREATE'::text, 'RENAME'::text, 'MOVE'::text, 'MERGE'::text, 'SPLIT'::text, 'ABOLISH'::text]))),
    CONSTRAINT org_change_events_check CHECK (((change_type = 'CREATE'::text) OR (department_id IS NOT NULL))),
    CONSTRAINT org_change_events_check1 CHECK (((status <> ALL (ARRAY['PREVIEWED'::text, 'APPROVED'::text, 'APPLIED'::text])) OR (impact_json IS NOT NULL))),
    CONSTRAINT org_change_events_check2 CHECK (((status = 'APPLIED'::text) = (applied_at IS NOT NULL))),
    CONSTRAINT org_change_events_impact_json_check CHECK (((impact_json IS NULL) OR (jsonb_typeof(impact_json) = 'object'::text))),
    CONSTRAINT org_change_events_status_check CHECK ((status = ANY (ARRAY['DRAFT'::text, 'PREVIEWED'::text, 'APPROVED'::text, 'APPLIED'::text, 'CANCELLED'::text])))
);

CREATE TABLE iam.org_sync_runs (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    source text NOT NULL,
    source_revision text NOT NULL,
    source_cursor text,
    is_complete boolean DEFAULT false NOT NULL,
    state text DEFAULT 'STAGING'::text NOT NULL,
    diff jsonb,
    errors jsonb,
    started_by uuid,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    applied_at timestamp with time zone,
    row_version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT org_sync_runs_check CHECK (((state <> ALL (ARRAY['VALIDATED'::text, 'APPLYING'::text, 'APPLIED'::text])) OR is_complete)),
    CONSTRAINT org_sync_runs_check1 CHECK (((state = 'APPLIED'::text) = (applied_at IS NOT NULL))),
    CONSTRAINT org_sync_runs_state_check CHECK ((state = ANY (ARRAY['STAGING'::text, 'VALIDATING'::text, 'VALIDATED'::text, 'APPLYING'::text, 'APPLIED'::text, 'REJECTED'::text, 'FAILED'::text])))
);

CREATE TABLE iam.org_sync_settings (
    organization_id uuid NOT NULL,
    max_department_change_ratio numeric(5,4) DEFAULT 0.05 NOT NULL,
    max_person_change_ratio numeric(5,4) DEFAULT 0.03 NOT NULL,
    updated_by uuid NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    row_version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT org_sync_settings_max_department_change_ratio_check CHECK (((max_department_change_ratio >= (0)::numeric) AND (max_department_change_ratio <= (1)::numeric))),
    CONSTRAINT org_sync_settings_max_person_change_ratio_check CHECK (((max_person_change_ratio >= (0)::numeric) AND (max_person_change_ratio <= (1)::numeric)))
);

CREATE TABLE iam.org_sync_staging (
    run_id uuid NOT NULL,
    record_type text NOT NULL,
    external_key text NOT NULL,
    payload jsonb NOT NULL,
    validation_status text DEFAULT 'PENDING'::text NOT NULL,
    errors jsonb,
    CONSTRAINT org_sync_staging_check CHECK (((validation_status <> 'INVALID'::text) OR (errors IS NOT NULL))),
    CONSTRAINT org_sync_staging_record_type_check CHECK ((record_type = ANY (ARRAY['DEPARTMENT'::text, 'EMPLOYEE'::text, 'ASSIGNMENT'::text]))),
    CONSTRAINT org_sync_staging_validation_status_check CHECK ((validation_status = ANY (ARRAY['PENDING'::text, 'VALID'::text, 'INVALID'::text])))
);

CREATE TABLE iam.organizations (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    name text NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    external_key text,
    active boolean DEFAULT true NOT NULL
);

CREATE TABLE iam.permission_levels (
    level text NOT NULL,
    rank smallint NOT NULL,
    resource_type text NOT NULL,
    permission_code text NOT NULL,
    CONSTRAINT permission_levels_level_check CHECK ((level = ANY (ARRAY['VIEW'::text, 'DOWNLOAD'::text, 'EDIT'::text, 'MANAGE'::text]))),
    CONSTRAINT permission_levels_rank_check CHECK (((rank >= 1) AND (rank <= 4))),
    CONSTRAINT permission_levels_resource_type_check CHECK ((resource_type = ANY (ARRAY['FOLDER'::text, 'DOCUMENT'::text])))
);

CREATE TABLE iam.permissions (
    code text NOT NULL
);

CREATE TABLE iam.persons (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    display_name text NOT NULL,
    status text DEFAULT 'ACTIVE'::text NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    row_version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT persons_status_check CHECK ((status = ANY (ARRAY['ACTIVE'::text, 'INACTIVE'::text])))
);

CREATE TABLE iam.policy_change_approvals (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    request_id uuid NOT NULL,
    approver_id uuid NOT NULL,
    approval_kind text NOT NULL,
    source_resource_id uuid,
    change_hash bytea NOT NULL,
    decision text NOT NULL,
    reason text,
    decided_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT policy_change_approvals_approval_kind_check CHECK ((approval_kind = ANY (ARRAY['POLICY'::text, 'SOURCE_OWNER'::text]))),
    CONSTRAINT policy_change_approvals_check CHECK (((approval_kind = 'SOURCE_OWNER'::text) = (source_resource_id IS NOT NULL))),
    CONSTRAINT policy_change_approvals_decision_check CHECK ((decision = ANY (ARRAY['APPROVE'::text, 'REJECT'::text])))
);

CREATE TABLE iam.policy_change_requests (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    target_resource_id uuid,
    target_user_id uuid,
    change_type text NOT NULL,
    is_expansion boolean NOT NULL,
    expected_revision bigint NOT NULL,
    change_hash bytea NOT NULL,
    payload jsonb NOT NULL,
    reason text NOT NULL,
    impact_summary jsonb,
    requested_by uuid NOT NULL,
    state text DEFAULT 'PENDING'::text NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    applied_at timestamp with time zone,
    row_version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT policy_change_requests_check CHECK ((num_nonnulls(target_resource_id, target_user_id) >= 1)),
    CONSTRAINT policy_change_requests_state_check CHECK ((state = ANY (ARRAY['PENDING'::text, 'APPROVED'::text, 'APPLIED'::text, 'REJECTED'::text, 'INVALIDATED'::text])))
);

CREATE TABLE iam.policy_epoch (
    organization_id uuid NOT NULL,
    revision bigint DEFAULT 1 NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE iam.policy_settings (
    organization_id uuid NOT NULL,
    deny_rules_enabled boolean DEFAULT false NOT NULL,
    show_restricted_source_badge boolean DEFAULT false NOT NULL,
    updated_by uuid,
    updated_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE iam.policy_template_entries (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    template_id uuid NOT NULL,
    subject_kind text NOT NULL,
    principal_id uuid,
    include_descendants boolean DEFAULT false NOT NULL,
    action text NOT NULL,
    effect text NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT policy_template_entries_check CHECK (((subject_kind = 'PRINCIPAL'::text) = (principal_id IS NOT NULL))),
    CONSTRAINT policy_template_entries_check1 CHECK (((NOT include_descendants) OR (subject_kind <> 'CASE_PARTICIPANTS'::text))),
    CONSTRAINT policy_template_entries_effect_check CHECK ((effect = ANY (ARRAY['ALLOW'::text, 'DENY'::text]))),
    CONSTRAINT policy_template_entries_subject_kind_check CHECK ((subject_kind = ANY (ARRAY['OWNER_DEPARTMENT'::text, 'RECEIVED_DEPARTMENT'::text, 'PRIMARY_DEPARTMENT'::text, 'TASK_DEPARTMENTS'::text, 'CASE_PARTICIPANTS'::text, 'PRINCIPAL'::text])))
);

CREATE TABLE iam.policy_templates (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    department_id uuid,
    resource_type text NOT NULL,
    classification_level smallint NOT NULL,
    name text,
    sharing_scope text NOT NULL,
    department_scope_mode text NOT NULL,
    customer_scope_mode text NOT NULL,
    project_scope_mode text NOT NULL,
    inherit_acl boolean NOT NULL,
    revision bigint DEFAULT 1 NOT NULL,
    status text DEFAULT 'DRAFT'::text NOT NULL,
    policy_change_id uuid,
    created_by uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    activated_at timestamp with time zone,
    retired_at timestamp with time zone,
    row_version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT policy_templates_check CHECK (((status <> 'ACTIVE'::text) OR (policy_change_id IS NOT NULL))),
    CONSTRAINT policy_templates_check1 CHECK (((status = 'DRAFT'::text) = (activated_at IS NULL))),
    CONSTRAINT policy_templates_classification_level_check CHECK (((classification_level >= 0) AND (classification_level <= 3))),
    CONSTRAINT policy_templates_customer_scope_mode_check CHECK ((customer_scope_mode = ANY (ARRAY['RESTRICTED'::text, 'NOT_APPLICABLE'::text]))),
    CONSTRAINT policy_templates_department_scope_mode_check CHECK ((department_scope_mode = ANY (ARRAY['RESTRICTED'::text, 'NOT_APPLICABLE'::text]))),
    CONSTRAINT policy_templates_project_scope_mode_check CHECK ((project_scope_mode = ANY (ARRAY['RESTRICTED'::text, 'NOT_APPLICABLE'::text]))),
    CONSTRAINT policy_templates_resource_type_check CHECK ((resource_type = ANY (ARRAY['DOCUMENT'::text, 'VOICE'::text, 'CASE'::text, 'ISSUE'::text, 'KNOWLEDGE_VERSION'::text, 'FOLDER'::text]))),
    CONSTRAINT policy_templates_revision_check CHECK ((revision > 0)),
    CONSTRAINT policy_templates_sharing_scope_check CHECK ((sharing_scope = ANY (ARRAY['ORGANIZATION'::text, 'DEPARTMENT'::text, 'STAKEHOLDERS'::text]))),
    CONSTRAINT policy_templates_status_check CHECK ((status = ANY (ARRAY['DRAFT'::text, 'ACTIVE'::text, 'RETIRED'::text])))
);

CREATE TABLE iam.principals (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    kind text NOT NULL,
    user_id uuid,
    department_id uuid,
    group_id uuid,
    role_id uuid,
    service_account_id uuid,
    person_id uuid,
    CONSTRAINT principals_check CHECK (((kind = 'USER'::text) = (user_id IS NOT NULL))),
    CONSTRAINT principals_check1 CHECK (((kind = 'DEPARTMENT'::text) = (department_id IS NOT NULL))),
    CONSTRAINT principals_check2 CHECK (((kind = 'GROUP'::text) = (group_id IS NOT NULL))),
    CONSTRAINT principals_check3 CHECK (((kind = 'ROLE'::text) = (role_id IS NOT NULL))),
    CONSTRAINT principals_kind_check CHECK ((kind = ANY (ARRAY['USER'::text, 'DEPARTMENT'::text, 'GROUP'::text, 'ROLE'::text, 'EVERYONE'::text, 'SERVICE_ACCOUNT'::text]))),
    CONSTRAINT principals_person_chk CHECK (((kind = 'USER'::text) = (person_id IS NOT NULL))),
    CONSTRAINT principals_service_account_chk CHECK (((kind = 'SERVICE_ACCOUNT'::text) = (service_account_id IS NOT NULL))),
    CONSTRAINT principals_single_target_chk CHECK ((num_nonnulls(user_id, department_id, group_id, role_id, service_account_id) =
CASE kind
    WHEN 'EVERYONE'::text THEN 0
    ELSE 1
END))
);

CREATE TABLE iam.projects (
    id uuid NOT NULL,
    resource_type text DEFAULT 'PROJECT'::text NOT NULL,
    organization_id uuid NOT NULL,
    customer_id uuid NOT NULL,
    code text NOT NULL,
    name text NOT NULL,
    CONSTRAINT projects_resource_type_check CHECK ((resource_type = 'PROJECT'::text))
);

CREATE TABLE iam.resource_dependencies (
    resource_id uuid NOT NULL,
    depends_on_resource_id uuid NOT NULL,
    required_action text DEFAULT 'READ'::text NOT NULL,
    released_by_review_id uuid,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT resource_dependencies_check CHECK ((resource_id <> depends_on_resource_id))
);

CREATE TABLE iam.resource_dependency_closure (
    resource_id uuid NOT NULL,
    source_resource_id uuid NOT NULL,
    action text NOT NULL
);

CREATE TABLE iam.resource_policies (
    resource_id uuid NOT NULL,
    acl_id uuid NOT NULL,
    classification_level smallint,
    sharing_scope text NOT NULL,
    parent_resource_id uuid,
    inherit_acl boolean DEFAULT true NOT NULL,
    department_scope_mode text NOT NULL,
    customer_scope_mode text NOT NULL,
    project_scope_mode text NOT NULL,
    policy_revision bigint DEFAULT 1 NOT NULL,
    effective_policy_hash bytea NOT NULL,
    blocked boolean DEFAULT false NOT NULL,
    blocked_reason text,
    row_version bigint DEFAULT 0 NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    organization_id uuid NOT NULL,
    owner_department_id uuid,
    template_id uuid,
    template_revision bigint,
    acl_origin text DEFAULT 'INHERITED'::text NOT NULL,
    override_reason text,
    direct_acl_id uuid,
    CONSTRAINT resource_policies_acl_origin_check CHECK ((acl_origin = ANY (ARRAY['TEMPLATE'::text, 'INHERITED'::text, 'OVERRIDE'::text]))),
    CONSTRAINT resource_policies_check CHECK (((parent_resource_id IS NULL) OR (parent_resource_id <> resource_id))),
    CONSTRAINT resource_policies_check1 CHECK (((NOT blocked) OR (blocked_reason IS NOT NULL))),
    CONSTRAINT resource_policies_classification_level_check CHECK (((classification_level >= 0) AND (classification_level <= 3))),
    CONSTRAINT resource_policies_customer_scope_mode_check CHECK ((customer_scope_mode = ANY (ARRAY['RESTRICTED'::text, 'NOT_APPLICABLE'::text]))),
    CONSTRAINT resource_policies_department_scope_mode_check CHECK ((department_scope_mode = ANY (ARRAY['RESTRICTED'::text, 'NOT_APPLICABLE'::text]))),
    CONSTRAINT resource_policies_direct_acl_chk CHECK (((direct_acl_id IS NULL) OR ((acl_origin = 'OVERRIDE'::text) AND inherit_acl))),
    CONSTRAINT resource_policies_inherit_base_chk CHECK (((NOT ((acl_origin = 'OVERRIDE'::text) AND inherit_acl)) OR (parent_resource_id IS NOT NULL) OR (template_id IS NOT NULL))),
    CONSTRAINT resource_policies_inherited_chk CHECK (((acl_origin <> 'INHERITED'::text) OR (inherit_acl AND (template_id IS NULL)))),
    CONSTRAINT resource_policies_override_reason_chk CHECK (
CASE
    WHEN (acl_origin = 'OVERRIDE'::text) THEN (COALESCE(length(btrim(override_reason)), 0) > 0)
    ELSE (override_reason IS NULL)
END),
    CONSTRAINT resource_policies_project_scope_mode_check CHECK ((project_scope_mode = ANY (ARRAY['RESTRICTED'::text, 'NOT_APPLICABLE'::text]))),
    CONSTRAINT resource_policies_sharing_scope_check CHECK ((sharing_scope = ANY (ARRAY['ORGANIZATION'::text, 'DEPARTMENT'::text, 'STAKEHOLDERS'::text]))),
    CONSTRAINT resource_policies_template_origin_chk CHECK (((acl_origin <> 'TEMPLATE'::text) OR (template_id IS NOT NULL))),
    CONSTRAINT resource_policies_template_pair_chk CHECK (((template_id IS NULL) = (template_revision IS NULL)))
);

CREATE TABLE iam.resource_policy_paths (
    resource_id uuid NOT NULL,
    ancestor_resource_id uuid NOT NULL,
    ancestor_acl_id uuid,
    depth smallint NOT NULL,
    CONSTRAINT resource_policy_paths_depth_check CHECK (((depth >= 1) AND (depth <= 128)))
);

CREATE TABLE iam.resource_scope_values (
    resource_id uuid NOT NULL,
    dimension text NOT NULL,
    department_id uuid,
    customer_id uuid,
    project_id uuid,
    CONSTRAINT resource_scope_values_check CHECK (((dimension = 'DEPARTMENT'::text) = (department_id IS NOT NULL))),
    CONSTRAINT resource_scope_values_check1 CHECK (((dimension = 'CUSTOMER'::text) = (customer_id IS NOT NULL))),
    CONSTRAINT resource_scope_values_check2 CHECK (((dimension = 'PROJECT'::text) = (project_id IS NOT NULL))),
    CONSTRAINT resource_scope_values_check3 CHECK ((num_nonnulls(department_id, customer_id, project_id) = 1)),
    CONSTRAINT resource_scope_values_dimension_check CHECK ((dimension = ANY (ARRAY['DEPARTMENT'::text, 'CUSTOMER'::text, 'PROJECT'::text])))
);

CREATE TABLE iam.role_bindings (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    assignment_id uuid NOT NULL,
    role_id uuid NOT NULL,
    status text DEFAULT 'ACTIVE'::text NOT NULL,
    valid_from timestamp with time zone DEFAULT now() NOT NULL,
    valid_to timestamp with time zone,
    granted_by uuid,
    policy_change_id uuid,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT role_bindings_check CHECK (((valid_to IS NULL) OR (valid_to > valid_from))),
    CONSTRAINT role_bindings_status_check CHECK ((status = ANY (ARRAY['PENDING_APPROVAL'::text, 'ACTIVE'::text, 'REVOKED'::text])))
);

CREATE TABLE iam.role_permissions (
    role_id uuid NOT NULL,
    permission_code text NOT NULL
);

CREATE TABLE iam.roles (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    code text NOT NULL,
    description text
);

CREATE TABLE iam.scope_grants (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    principal_id uuid NOT NULL,
    dimension text NOT NULL,
    department_id uuid,
    customer_id uuid,
    project_id uuid,
    valid_from timestamp with time zone DEFAULT now() NOT NULL,
    expires_at timestamp with time zone,
    granted_by uuid,
    CONSTRAINT scope_grants_check CHECK (((dimension = 'DEPARTMENT'::text) = (department_id IS NOT NULL))),
    CONSTRAINT scope_grants_check1 CHECK (((dimension = 'CUSTOMER'::text) = (customer_id IS NOT NULL))),
    CONSTRAINT scope_grants_check2 CHECK (((dimension = 'PROJECT'::text) = (project_id IS NOT NULL))),
    CONSTRAINT scope_grants_check3 CHECK ((num_nonnulls(department_id, customer_id, project_id) = 1)),
    CONSTRAINT scope_grants_check4 CHECK (((expires_at IS NULL) OR (expires_at > valid_from))),
    CONSTRAINT scope_grants_dimension_check CHECK ((dimension = ANY (ARRAY['DEPARTMENT'::text, 'CUSTOMER'::text, 'PROJECT'::text])))
);

CREATE TABLE iam.secured_resources (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    resource_type text NOT NULL,
    owner_id uuid,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT secured_resources_resource_type_check CHECK ((resource_type = ANY (ARRAY['ORGANIZATION'::text, 'CUSTOMER'::text, 'PROJECT'::text, 'CONTAINER'::text, 'DOCUMENT'::text, 'ISSUE'::text, 'KNOWLEDGE_VERSION'::text, 'POLICY_ADMIN'::text, 'INGESTION_CONNECTOR'::text, 'FOLDER'::text])))
);

CREATE TABLE iam.service_accounts (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    code text NOT NULL,
    display_name text NOT NULL,
    owner_department_id uuid NOT NULL,
    active boolean DEFAULT false NOT NULL,
    created_by uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    deactivated_at timestamp with time zone,
    row_version bigint DEFAULT 0 NOT NULL
);

CREATE TABLE iam.session_contexts (
    session_id character(36) NOT NULL,
    account_id uuid NOT NULL,
    employment_id uuid NOT NULL,
    assignment_id uuid,
    context_revision bigint DEFAULT 1 NOT NULL,
    auth_version bigint NOT NULL,
    policy_epoch bigint,
    selected_at timestamp with time zone,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT session_contexts_check CHECK (((assignment_id IS NULL) = (selected_at IS NULL)))
);

CREATE TABLE iam.succession_items (
    event_id uuid NOT NULL,
    organization_id uuid NOT NULL,
    resource_id uuid NOT NULL,
    resource_type text NOT NULL,
    classification_level smallint,
    source_department_id uuid NOT NULL,
    successor_department_id uuid NOT NULL,
    state text DEFAULT 'PENDING_REVIEW'::text NOT NULL,
    CONSTRAINT succession_items_state_check CHECK ((state = ANY (ARRAY['PENDING_REVIEW'::text, 'RESOLVED'::text])))
);

CREATE TABLE iam.users (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    login text NOT NULL,
    display_name text NOT NULL,
    password_hash text,
    clearance_level smallint,
    active boolean DEFAULT true NOT NULL,
    auth_version bigint DEFAULT 0 NOT NULL,
    row_version bigint DEFAULT 0 NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    deactivated_at timestamp with time zone,
    person_id uuid NOT NULL,
    CONSTRAINT users_clearance_level_check CHECK (((clearance_level >= 0) AND (clearance_level <= 3))),
    CONSTRAINT users_password_hash_check CHECK (((password_hash IS NULL) OR (password_hash !~ '^\s*$'::text)))
);

CREATE VIEW iam.user_accounts AS
 SELECT id,
    person_id,
    organization_id,
    login,
    active,
    auth_version,
    row_version,
    created_at,
    deactivated_at
   FROM iam.users;

CREATE TABLE iam.user_roles (
    user_id uuid NOT NULL,
    role_id uuid NOT NULL,
    valid_from timestamp with time zone DEFAULT now() NOT NULL,
    expires_at timestamp with time zone,
    granted_by uuid,
    CONSTRAINT user_roles_check CHECK (((expires_at IS NULL) OR (expires_at > valid_from)))
);

CREATE TABLE ingestion.connector_scope_values (
    connector_id uuid NOT NULL,
    organization_id uuid NOT NULL,
    dimension text NOT NULL,
    customer_id uuid,
    project_id uuid,
    CONSTRAINT connector_scope_values_check CHECK (((dimension = 'CUSTOMER'::text) = (customer_id IS NOT NULL))),
    CONSTRAINT connector_scope_values_check1 CHECK (((dimension = 'PROJECT'::text) = (project_id IS NOT NULL))),
    CONSTRAINT connector_scope_values_check2 CHECK ((num_nonnulls(customer_id, project_id) = 1)),
    CONSTRAINT connector_scope_values_dimension_check CHECK ((dimension = ANY (ARRAY['CUSTOMER'::text, 'PROJECT'::text])))
);

CREATE TABLE ingestion.ingestion_connectors (
    id uuid NOT NULL,
    resource_type text DEFAULT 'INGESTION_CONNECTOR'::text NOT NULL,
    organization_id uuid NOT NULL,
    name text NOT NULL,
    connector_type text NOT NULL,
    owner_department_id uuid NOT NULL,
    service_account_id uuid,
    customer_scope_mode text DEFAULT 'RESTRICTED'::text NOT NULL,
    project_scope_mode text DEFAULT 'RESTRICTED'::text NOT NULL,
    default_acl_id uuid,
    raw_classification smallint,
    clean_policy text,
    secret_ref text,
    enabled boolean DEFAULT false NOT NULL,
    created_by uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    row_version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT ingestion_connectors_check CHECK (((NOT enabled) OR ((service_account_id IS NOT NULL) AND (clean_policy IS NOT NULL)))),
    CONSTRAINT ingestion_connectors_connector_type_check CHECK ((connector_type = ANY (ARRAY['MANUAL'::text, 'CSV_UPLOAD'::text, 'FILE_DROP'::text, 'MAIL'::text, 'CALL_CENTER'::text, 'API'::text]))),
    CONSTRAINT ingestion_connectors_customer_scope_mode_check CHECK ((customer_scope_mode = ANY (ARRAY['RESTRICTED'::text, 'NOT_APPLICABLE'::text]))),
    CONSTRAINT ingestion_connectors_project_scope_mode_check CHECK ((project_scope_mode = ANY (ARRAY['RESTRICTED'::text, 'NOT_APPLICABLE'::text]))),
    CONSTRAINT ingestion_connectors_raw_classification_check CHECK (((raw_classification >= 0) AND (raw_classification <= 3))),
    CONSTRAINT ingestion_connectors_resource_type_check CHECK ((resource_type = 'INGESTION_CONNECTOR'::text))
);

CREATE TABLE ingestion.ingestion_runs (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    connector_id uuid NOT NULL,
    job_id uuid NOT NULL,
    trigger_kind text NOT NULL,
    requested_by uuid,
    job_authorization_id uuid NOT NULL,
    service_account_id uuid NOT NULL,
    state text DEFAULT 'WAITING'::text NOT NULL,
    source_cursor text,
    source_revision text,
    fetched_count integer DEFAULT 0 NOT NULL,
    quarantined_count integer DEFAULT 0 NOT NULL,
    retry_of_run_id uuid,
    idempotency_key text NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    started_at timestamp with time zone,
    finished_at timestamp with time zone,
    error_code text,
    row_version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT ingestion_runs_check CHECK (((trigger_kind = 'USER'::text) = (requested_by IS NOT NULL))),
    CONSTRAINT ingestion_runs_check1 CHECK (((state <> 'RUNNING'::text) OR (started_at IS NOT NULL))),
    CONSTRAINT ingestion_runs_check2 CHECK (((state <> ALL (ARRAY['SUCCEEDED'::text, 'PARTIAL'::text, 'FAILED'::text, 'BLOCKED_AUTH'::text, 'CANCELLED'::text])) OR (finished_at IS NOT NULL))),
    CONSTRAINT ingestion_runs_check3 CHECK (((state <> ALL (ARRAY['FAILED'::text, 'BLOCKED_AUTH'::text])) OR (error_code IS NOT NULL))),
    CONSTRAINT ingestion_runs_fetched_count_check CHECK ((fetched_count >= 0)),
    CONSTRAINT ingestion_runs_quarantined_count_check CHECK ((quarantined_count >= 0)),
    CONSTRAINT ingestion_runs_state_check CHECK ((state = ANY (ARRAY['WAITING'::text, 'RUNNING'::text, 'SUCCEEDED'::text, 'PARTIAL'::text, 'FAILED'::text, 'BLOCKED_AUTH'::text, 'CANCELLED'::text]))),
    CONSTRAINT ingestion_runs_trigger_kind_check CHECK ((trigger_kind = ANY (ARRAY['USER'::text, 'SCHEDULE'::text])))
);

CREATE TABLE ingestion.ingestion_steps (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    run_id uuid NOT NULL,
    step text NOT NULL,
    item_key text,
    issue_id uuid,
    attempt integer DEFAULT 1 NOT NULL,
    state text DEFAULT 'WAITING'::text NOT NULL,
    retryable boolean DEFAULT false NOT NULL,
    retry_of_step_id uuid,
    executor_service_account_id uuid,
    executor_account_id uuid,
    input_revision text,
    output_revision text,
    authz_policy_epoch bigint,
    pipeline_run_id uuid,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    started_at timestamp with time zone,
    finished_at timestamp with time zone,
    error_code text,
    quarantine_reason text,
    CONSTRAINT ingestion_steps_attempt_check CHECK ((attempt >= 1)),
    CONSTRAINT ingestion_steps_check CHECK (((state = 'QUARANTINED'::text) = (quarantine_reason IS NOT NULL))),
    CONSTRAINT ingestion_steps_check1 CHECK (((state <> 'RUNNING'::text) OR (started_at IS NOT NULL))),
    CONSTRAINT ingestion_steps_check2 CHECK (((state <> ALL (ARRAY['SUCCEEDED'::text, 'FAILED'::text, 'QUARANTINED'::text, 'BLOCKED_AUTH'::text, 'SKIPPED'::text])) OR (finished_at IS NOT NULL))),
    CONSTRAINT ingestion_steps_check3 CHECK (((state <> ALL (ARRAY['FAILED'::text, 'BLOCKED_AUTH'::text])) OR (error_code IS NOT NULL))),
    CONSTRAINT ingestion_steps_check4 CHECK (((retry_of_step_id IS NULL) = (attempt = 1))),
    CONSTRAINT ingestion_steps_check5 CHECK ((num_nonnulls(executor_service_account_id, executor_account_id) <= 1)),
    CONSTRAINT ingestion_steps_state_check CHECK ((state = ANY (ARRAY['WAITING'::text, 'RUNNING'::text, 'SUCCEEDED'::text, 'FAILED'::text, 'QUARANTINED'::text, 'BLOCKED_AUTH'::text, 'SKIPPED'::text]))),
    CONSTRAINT ingestion_steps_step_check CHECK ((step = ANY (ARRAY['FETCH'::text, 'STORE_RAW'::text, 'CLASSIFY'::text, 'CLEAN'::text, 'PII_REVIEW'::text, 'AI_ANALYSIS'::text, 'LINK_CASE'::text])))
);

CREATE TABLE ingestion.job_authorization_actions (
    authorization_id uuid NOT NULL,
    action text NOT NULL
);

CREATE TABLE ingestion.job_authorizations (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    job_id uuid NOT NULL,
    initiator_kind text NOT NULL,
    requester_account_id uuid,
    requester_person_id uuid,
    requester_assignment_id uuid,
    context_revision bigint,
    service_account_id uuid NOT NULL,
    connector_id uuid,
    resource_id uuid,
    resource_revision bigint,
    policy_epoch bigint NOT NULL,
    request_id uuid NOT NULL,
    issued_at timestamp with time zone DEFAULT now() NOT NULL,
    expires_at timestamp with time zone NOT NULL,
    revoked_at timestamp with time zone,
    revoked_reason text,
    CONSTRAINT job_authorizations_check CHECK (((initiator_kind = 'USER'::text) = (requester_account_id IS NOT NULL))),
    CONSTRAINT job_authorizations_check1 CHECK (((initiator_kind <> 'USER'::text) OR ((requester_assignment_id IS NOT NULL) AND (context_revision IS NOT NULL)))),
    CONSTRAINT job_authorizations_check2 CHECK (((initiator_kind <> 'SCHEDULE'::text) OR ((requester_assignment_id IS NULL) AND (connector_id IS NOT NULL)))),
    CONSTRAINT job_authorizations_check3 CHECK ((expires_at > issued_at)),
    CONSTRAINT job_authorizations_check4 CHECK (((revoked_at IS NULL) = (revoked_reason IS NULL))),
    CONSTRAINT job_authorizations_check5 CHECK (((requester_account_id IS NULL) = (requester_person_id IS NULL))),
    CONSTRAINT job_authorizations_initiator_kind_check CHECK ((initiator_kind = ANY (ARRAY['USER'::text, 'SCHEDULE'::text])))
);

CREATE TABLE intake.blobs (
    blob_key text NOT NULL,
    sha256 bytea NOT NULL,
    size_bytes bigint NOT NULL,
    mime text NOT NULL,
    zone text NOT NULL,
    state text DEFAULT 'STAGED'::text NOT NULL,
    created_by uuid,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT blobs_sha256_check CHECK ((octet_length(sha256) = 32)),
    CONSTRAINT blobs_size_bytes_check CHECK ((size_bytes >= 0)),
    CONSTRAINT blobs_state_check CHECK ((state = ANY (ARRAY['STAGED'::text, 'ACTIVE'::text, 'ORPHANED'::text, 'PURGED'::text]))),
    CONSTRAINT blobs_zone_check CHECK ((zone = ANY (ARRAY['QUARANTINE'::text, 'CLEAN'::text, 'RAW_SENSITIVE'::text])))
);

CREATE TABLE intake.data_provenance (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    dataset_id uuid NOT NULL,
    document_version_id uuid,
    knowledge_version_id uuid,
    issue_id uuid,
    source_record_key text,
    transformations jsonb DEFAULT '[]'::jsonb NOT NULL,
    review_status text DEFAULT 'PENDING'::text NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT data_provenance_check CHECK ((num_nonnulls(document_version_id, knowledge_version_id, issue_id) = 1)),
    CONSTRAINT data_provenance_review_status_check CHECK ((review_status = ANY (ARRAY['PENDING'::text, 'REVIEWED'::text, 'REJECTED'::text])))
);

CREATE TABLE intake.document_folders (
    id uuid NOT NULL,
    resource_type text DEFAULT 'FOLDER'::text NOT NULL,
    organization_id uuid NOT NULL,
    owner_department_id uuid NOT NULL,
    parent_id uuid,
    name text NOT NULL,
    created_by uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    archived_at timestamp with time zone,
    archived_by uuid,
    CONSTRAINT document_folders_check CHECK (((parent_id IS NULL) OR (parent_id <> id))),
    CONSTRAINT document_folders_check1 CHECK (((archived_at IS NULL) = (archived_by IS NULL))),
    CONSTRAINT document_folders_name_check CHECK (((length(btrim(name)) >= 1) AND (length(btrim(name)) <= 255))),
    CONSTRAINT document_folders_resource_type_check CHECK ((resource_type = 'FOLDER'::text))
);

CREATE TABLE intake.document_versions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    document_id uuid NOT NULL,
    version_no integer NOT NULL,
    blob_key text NOT NULL,
    sha256 bytea NOT NULL,
    mime text NOT NULL,
    parse_status text DEFAULT 'PENDING'::text NOT NULL,
    dataset_id uuid,
    created_by uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    publish_state text DEFAULT 'DRAFT'::text NOT NULL,
    published_by uuid,
    published_at timestamp with time zone,
    parse_result jsonb,
    CONSTRAINT document_parse_result_state_ck CHECK (((parse_result IS NULL) OR ((parse_status = 'PARSED'::text) AND (jsonb_typeof(parse_result) = 'array'::text)))),
    CONSTRAINT document_versions_parse_status_check CHECK ((parse_status = ANY (ARRAY['PENDING'::text, 'PARSED'::text, 'OCR_REQUIRED'::text, 'QUALITY_FAILED'::text, 'FAILED'::text]))),
    CONSTRAINT document_versions_publish_chk CHECK (((publish_state = 'DRAFT'::text) OR ((published_by IS NOT NULL) AND (published_at IS NOT NULL) AND (parse_status = 'PARSED'::text)))),
    CONSTRAINT document_versions_publish_state_check CHECK ((publish_state = ANY (ARRAY['DRAFT'::text, 'PUBLISHED'::text, 'RETIRED'::text]))),
    CONSTRAINT document_versions_version_no_check CHECK ((version_no > 0))
);

CREATE TABLE intake.documents (
    id uuid NOT NULL,
    resource_type text DEFAULT 'DOCUMENT'::text NOT NULL,
    title text NOT NULL,
    owner_department_id uuid NOT NULL,
    current_version_id uuid,
    row_version bigint DEFAULT 0 NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    folder_id uuid,
    disposed_at timestamp with time zone,
    disposed_by uuid,
    disposal_reason text,
    published_version_id uuid,
    active_index_revision_id uuid,
    CONSTRAINT documents_active_index_needs_published_chk CHECK (((active_index_revision_id IS NULL) OR (published_version_id IS NOT NULL))),
    CONSTRAINT documents_disposal_chk CHECK ((((disposed_at IS NULL) AND (disposed_by IS NULL) AND (disposal_reason IS NULL)) OR ((disposed_at IS NOT NULL) AND (disposed_by IS NOT NULL) AND (length(btrim(disposal_reason)) > 0)))),
    CONSTRAINT documents_resource_type_check CHECK ((resource_type = 'DOCUMENT'::text))
);

CREATE TABLE intake.source_datasets (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    source_type text NOT NULL,
    name text NOT NULL,
    source_uri text,
    retrieved_at timestamp with time zone,
    license_or_usage_basis text NOT NULL,
    allowed_uses text[] NOT NULL,
    generation_method text,
    reviewed_by uuid,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT source_datasets_check CHECK (((source_type <> 'SYNTHETIC'::text) OR (generation_method IS NOT NULL))),
    CONSTRAINT source_datasets_source_type_check CHECK ((source_type = ANY (ARRAY['PUBLIC'::text, 'SYNTHETIC'::text, 'INTERNAL'::text])))
);

CREATE TABLE knowledge.approval_line_steps (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    line_id uuid NOT NULL,
    step_order integer NOT NULL,
    step_kind text NOT NULL,
    department_id uuid NOT NULL,
    origin text DEFAULT 'AUTO'::text NOT NULL,
    added_reason text,
    excluded_reason text,
    excluded_by uuid,
    excluded_at timestamp with time zone,
    task_id uuid,
    policy_change_id uuid,
    state text DEFAULT 'PENDING'::text NOT NULL,
    decided_by uuid,
    decided_at timestamp with time zone,
    row_version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT approval_line_steps_check CHECK (((step_kind = 'FINAL'::text) = (step_order = 2))),
    CONSTRAINT approval_line_steps_check1 CHECK (((origin = 'ADDED'::text) = (COALESCE(length(btrim(added_reason)), 0) > 0))),
    CONSTRAINT approval_line_steps_check2 CHECK (((origin = 'ADDED'::text) OR (step_kind <> 'AGREE'::text) OR (task_id IS NOT NULL))),
    CONSTRAINT approval_line_steps_check3 CHECK (((step_kind = ANY (ARRAY['EXPANSION_OWNER'::text, 'EXPANSION_POLICY'::text])) = (policy_change_id IS NOT NULL))),
    CONSTRAINT approval_line_steps_check4 CHECK (((state = ANY (ARRAY['APPROVED'::text, 'RETURNED'::text, 'REJECTED'::text])) = ((decided_by IS NOT NULL) AND (decided_at IS NOT NULL)))),
    CONSTRAINT approval_line_steps_check5 CHECK (((origin = 'AUTO'::text) OR (step_kind = 'AGREE'::text))),
    CONSTRAINT approval_line_steps_check6 CHECK (((state <> 'EXCLUDED'::text) OR ((step_kind = 'AGREE'::text) AND (origin = 'AUTO'::text)))),
    CONSTRAINT approval_line_steps_check7 CHECK (((state = 'EXCLUDED'::text) = (COALESCE(length(btrim(excluded_reason)), 0) > 0))),
    CONSTRAINT approval_line_steps_check8 CHECK (((state = 'EXCLUDED'::text) = ((excluded_by IS NOT NULL) AND (excluded_at IS NOT NULL)))),
    CONSTRAINT approval_line_steps_origin_check CHECK ((origin = ANY (ARRAY['AUTO'::text, 'ADDED'::text]))),
    CONSTRAINT approval_line_steps_state_check CHECK ((state = ANY (ARRAY['PENDING'::text, 'OPEN'::text, 'APPROVED'::text, 'RETURNED'::text, 'REJECTED'::text, 'CANCELLED'::text, 'EXCLUDED'::text]))),
    CONSTRAINT approval_line_steps_step_kind_check CHECK ((step_kind = ANY (ARRAY['AGREE'::text, 'EXPANSION_OWNER'::text, 'EXPANSION_POLICY'::text, 'FINAL'::text]))),
    CONSTRAINT approval_line_steps_step_order_check CHECK ((step_order = ANY (ARRAY[1, 2])))
);

CREATE TABLE knowledge.approval_lines (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    issue_id uuid,
    version_id uuid NOT NULL,
    line_no integer NOT NULL,
    drafter_id uuid NOT NULL,
    submission_id uuid,
    state text DEFAULT 'COMPOSED'::text NOT NULL,
    composed_at timestamp with time zone DEFAULT now() NOT NULL,
    submitted_at timestamp with time zone,
    closed_at timestamp with time zone,
    row_version bigint DEFAULT 0 NOT NULL,
    CONSTRAINT approval_lines_check CHECK (((state = 'COMPOSED'::text) = (submission_id IS NULL))),
    CONSTRAINT approval_lines_check1 CHECK (((submission_id IS NULL) = (submitted_at IS NULL))),
    CONSTRAINT approval_lines_check2 CHECK (((state = ANY (ARRAY['APPROVED'::text, 'RETURNED'::text, 'REJECTED'::text, 'WITHDRAWN'::text])) = (closed_at IS NOT NULL))),
    CONSTRAINT approval_lines_line_no_check CHECK ((line_no > 0)),
    CONSTRAINT approval_lines_state_check CHECK ((state = ANY (ARRAY['COMPOSED'::text, 'IN_PROGRESS'::text, 'APPROVED'::text, 'RETURNED'::text, 'REJECTED'::text, 'WITHDRAWN'::text])))
);

CREATE TABLE knowledge.approval_step_decisions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    step_id uuid NOT NULL,
    line_id uuid NOT NULL,
    decision text NOT NULL,
    reason text,
    decided_by uuid NOT NULL,
    review_id uuid,
    decided_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT approval_step_decisions_check CHECK (((decision = 'APPROVE'::text) OR (COALESCE(length(btrim(reason)), 0) > 0))),
    CONSTRAINT approval_step_decisions_decision_check CHECK ((decision = ANY (ARRAY['APPROVE'::text, 'RETURN'::text, 'REJECT'::text])))
);

CREATE TABLE knowledge.chunk_embeddings (
    chunk_id uuid NOT NULL,
    embedding_model_version_id uuid NOT NULL,
    dims integer NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    model_role text DEFAULT 'EMBEDDING'::text NOT NULL,
    embedding public.vector NOT NULL,
    CONSTRAINT chunk_embeddings_dims_check CHECK ((dims > 0)),
    CONSTRAINT chunk_embeddings_dims_chk CHECK ((public.vector_dims(embedding) = dims)),
    CONSTRAINT chunk_embeddings_model_role_check CHECK ((model_role = 'EMBEDDING'::text))
);

CREATE TABLE knowledge.chunks (
    id uuid NOT NULL,
    index_revision_id uuid NOT NULL,
    ordinal integer NOT NULL,
    text text NOT NULL,
    text_hash bytea NOT NULL,
    token_count integer,
    source_locator jsonb NOT NULL,
    pipeline_run_id uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    acl_id uuid,
    policy_epoch bigint,
    search_tokens text,
    search_tsv tsvector GENERATED ALWAYS AS (to_tsvector('simple'::regconfig, COALESCE(search_tokens, ''::text))) STORED,
    CONSTRAINT chunks_ordinal_check CHECK ((ordinal >= 0))
);

CREATE TABLE knowledge.graph_entities (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    entity_type text NOT NULL,
    name text NOT NULL,
    name_key text NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT graph_entities_entity_type_check CHECK ((entity_type = ANY (ARRAY['PRODUCT'::text, 'SYMPTOM'::text, 'CAUSE'::text, 'ACTION'::text]))),
    CONSTRAINT graph_entities_name_check CHECK (((length(btrim(name)) >= 1) AND (length(btrim(name)) <= 80))),
    CONSTRAINT graph_entities_name_key_check CHECK (((length(name_key) >= 1) AND (length(name_key) <= 80)))
);

CREATE TABLE knowledge.graph_extractions (
    index_revision_id uuid NOT NULL,
    organization_id uuid NOT NULL,
    resource_id uuid NOT NULL,
    resource_type text NOT NULL,
    ontology_version text NOT NULL,
    mode text NOT NULL,
    entity_count integer NOT NULL,
    relation_count integer NOT NULL,
    extracted_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT graph_extractions_entity_count_check CHECK ((entity_count >= 0)),
    CONSTRAINT graph_extractions_mode_check CHECK ((mode = ANY (ARRAY['DUMMY'::text, 'MODEL'::text]))),
    CONSTRAINT graph_extractions_relation_count_check CHECK ((relation_count >= 0)),
    CONSTRAINT graph_extractions_resource_type_check CHECK ((resource_type = ANY (ARRAY['DOCUMENT'::text, 'KNOWLEDGE_VERSION'::text])))
);

CREATE TABLE knowledge.graph_mentions (
    index_revision_id uuid NOT NULL,
    entity_id uuid NOT NULL
);

CREATE TABLE knowledge.graph_relations (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    index_revision_id uuid NOT NULL,
    from_entity_id uuid NOT NULL,
    to_entity_id uuid NOT NULL,
    relation_type text NOT NULL,
    valid_from timestamp with time zone DEFAULT now() NOT NULL,
    valid_to timestamp with time zone,
    CONSTRAINT graph_relations_check CHECK ((from_entity_id <> to_entity_id)),
    CONSTRAINT graph_relations_check1 CHECK (((valid_to IS NULL) OR (valid_to >= valid_from))),
    CONSTRAINT graph_relations_relation_type_check CHECK ((relation_type = ANY (ARRAY['CAUSED_BY'::text, 'RESOLVED_BY'::text, 'AFFECTS'::text])))
);

CREATE TABLE knowledge.index_revisions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    version_id uuid,
    pipeline_version_id uuid NOT NULL,
    policy_revision bigint NOT NULL,
    effective_policy_hash bytea NOT NULL,
    security_metadata jsonb NOT NULL,
    vector_state text DEFAULT 'PENDING'::text NOT NULL,
    keyword_state text DEFAULT 'PENDING'::text NOT NULL,
    ready boolean GENERATED ALWAYS AS (((vector_state = 'READY'::text) AND (keyword_state = 'READY'::text))) STORED,
    chunk_count integer,
    superseded_at timestamp with time zone,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    source_kind text DEFAULT 'KNOWLEDGE_VERSION'::text NOT NULL,
    document_id uuid,
    document_version_id uuid,
    CONSTRAINT index_revisions_keyword_state_check CHECK ((keyword_state = ANY (ARRAY['PENDING'::text, 'WRITING'::text, 'READY'::text, 'FAILED'::text, 'DELETING'::text, 'DELETED'::text]))),
    CONSTRAINT index_revisions_source_chk CHECK ((((source_kind = 'KNOWLEDGE_VERSION'::text) AND (version_id IS NOT NULL) AND (document_version_id IS NULL) AND (document_id IS NULL)) OR ((source_kind = 'DOCUMENT_VERSION'::text) AND (version_id IS NULL) AND (document_version_id IS NOT NULL) AND (document_id IS NOT NULL)))),
    CONSTRAINT index_revisions_source_kind_check CHECK ((source_kind = ANY (ARRAY['KNOWLEDGE_VERSION'::text, 'DOCUMENT_VERSION'::text]))),
    CONSTRAINT index_revisions_vector_state_check CHECK ((vector_state = ANY (ARRAY['PENDING'::text, 'WRITING'::text, 'READY'::text, 'FAILED'::text, 'DELETING'::text, 'DELETED'::text])))
);

CREATE TABLE knowledge.issue_draft_origins (
    issue_id uuid NOT NULL,
    version_id uuid NOT NULL
);

CREATE TABLE knowledge.knowledge (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    title text NOT NULL,
    owner_id uuid NOT NULL,
    active_version_id uuid,
    active_index_revision_id uuid,
    row_version bigint DEFAULT 0 NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT knowledge_check CHECK (((active_version_id IS NULL) = (active_index_revision_id IS NULL)))
);

CREATE TABLE knowledge.knowledge_reuse (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    knowledge_version_id uuid NOT NULL,
    target_issue_id uuid NOT NULL,
    target_decision_id uuid NOT NULL,
    use_type text NOT NULL,
    reason text NOT NULL,
    recorded_by uuid NOT NULL,
    recorded_at timestamp with time zone DEFAULT now() NOT NULL,
    idempotency_key text NOT NULL,
    CONSTRAINT knowledge_reuse_use_type_check CHECK ((use_type = ANY (ARRAY['REFERENCED'::text, 'APPLIED'::text])))
);

CREATE TABLE knowledge.knowledge_sources (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    version_id uuid NOT NULL,
    document_version_id uuid,
    issue_id uuid,
    outcome_id uuid,
    source_locator jsonb NOT NULL,
    source_role text DEFAULT 'PRIMARY'::text NOT NULL,
    CONSTRAINT knowledge_sources_kind_chk CHECK ((((document_version_id IS NOT NULL) AND (issue_id IS NULL) AND (outcome_id IS NULL)) OR ((document_version_id IS NULL) AND (issue_id IS NOT NULL) AND (outcome_id IS NOT NULL)))),
    CONSTRAINT knowledge_sources_source_role_check CHECK ((source_role = ANY (ARRAY['PRIMARY'::text, 'RELATED'::text])))
);

CREATE TABLE knowledge.knowledge_version_edits (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    version_id uuid NOT NULL,
    editor_id uuid NOT NULL,
    body text NOT NULL,
    content_hash bytea NOT NULL,
    edited_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE knowledge.knowledge_versions (
    id uuid NOT NULL,
    resource_type text DEFAULT 'KNOWLEDGE_VERSION'::text NOT NULL,
    knowledge_id uuid NOT NULL,
    version_no integer NOT NULL,
    kind text NOT NULL,
    body text NOT NULL,
    ai_draft text,
    ai_analysis_id uuid,
    content_hash bytea NOT NULL,
    state text DEFAULT 'DRAFT'::text NOT NULL,
    retired_reason text,
    effective_from timestamp with time zone,
    expires_at timestamp with time zone,
    training_allowed boolean DEFAULT false NOT NULL,
    created_by uuid NOT NULL,
    submitted_by uuid,
    published_at timestamp with time zone,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    row_version bigint DEFAULT 0 NOT NULL,
    current_submission_id uuid,
    submitted_at timestamp with time zone,
    retire_note text,
    review_due_at timestamp with time zone,
    revised_from_id uuid,
    CONSTRAINT knowledge_versions_check CHECK (((state = 'RETIRED'::text) = (retired_reason IS NOT NULL))),
    CONSTRAINT knowledge_versions_check1 CHECK (((state <> ALL (ARRAY['PUBLISHED'::text, 'RETIRED'::text])) OR (published_at IS NOT NULL))),
    CONSTRAINT knowledge_versions_check2 CHECK (((expires_at IS NULL) OR (effective_from IS NULL) OR (expires_at > effective_from))),
    CONSTRAINT knowledge_versions_kind_check CHECK ((kind = ANY (ARRAY['SOLUTION'::text, 'LESSON'::text, 'REFERENCE'::text]))),
    CONSTRAINT knowledge_versions_resource_type_check CHECK ((resource_type = 'KNOWLEDGE_VERSION'::text)),
    CONSTRAINT knowledge_versions_retired_reason_check CHECK ((retired_reason = ANY (ARRAY['RETIRED'::text, 'SUPERSEDED'::text, 'SECURITY_BLOCK'::text]))),
    CONSTRAINT knowledge_versions_review_due_chk CHECK (((review_due_at IS NULL) OR (expires_at IS NULL) OR (review_due_at <= expires_at))),
    CONSTRAINT knowledge_versions_state_check CHECK ((state = ANY (ARRAY['DRAFT'::text, 'REVIEW'::text, 'APPROVED'::text, 'PUBLISHED'::text, 'RETIRED'::text]))),
    CONSTRAINT knowledge_versions_version_no_check CHECK ((version_no > 0))
);

CREATE VIEW knowledge.review_due_items AS
 SELECT kv.id AS knowledge_version_id,
    k.id AS knowledge_id,
    k.organization_id,
    k.title,
    kv.version_no,
    k.owner_id,
    rp.owner_department_id,
    kv.review_due_at,
    kv.expires_at,
    (k.active_version_id = kv.id) AS is_active_version
   FROM ((knowledge.knowledge_versions kv
     JOIN knowledge.knowledge k ON ((k.id = kv.knowledge_id)))
     LEFT JOIN iam.resource_policies rp ON ((rp.resource_id = kv.id)))
  WHERE ((kv.state = 'PUBLISHED'::text) AND (kv.review_due_at <= now()));

CREATE TABLE knowledge.reviews (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    version_id uuid NOT NULL,
    reviewer_id uuid NOT NULL,
    decision text NOT NULL,
    reason text,
    content_hash bytea NOT NULL,
    acl_hash bytea NOT NULL,
    effective_policy_hash bytea NOT NULL,
    source_revisions_hash bytea NOT NULL,
    reviewed_at timestamp with time zone DEFAULT now() NOT NULL,
    distribution_targets_hash bytea,
    submission_id uuid,
    targets_before jsonb,
    targets_after jsonb,
    CONSTRAINT reviews_check CHECK (((decision = 'APPROVE'::text) OR (reason IS NOT NULL))),
    CONSTRAINT reviews_decision_check CHECK ((decision = ANY (ARRAY['APPROVE'::text, 'REJECT'::text, 'RETURN'::text]))),
    CONSTRAINT reviews_targets_adjust_chk CHECK ((((targets_before IS NULL) = (targets_after IS NULL)) AND ((targets_after IS NULL) OR ((decision = 'APPROVE'::text) AND (targets_before IS DISTINCT FROM targets_after)))))
);

CREATE TABLE knowledge.sharing_reviews (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    version_id uuid NOT NULL,
    old_policy_hash bytea NOT NULL,
    new_policy_hash bytea NOT NULL,
    new_acl_id uuid NOT NULL,
    redaction_summary text NOT NULL,
    reason text NOT NULL,
    content_hash bytea NOT NULL,
    policy_change_id uuid NOT NULL,
    reviewer_id uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL
);

CREATE TABLE knowledge.submissions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    version_id uuid NOT NULL,
    submission_no integer NOT NULL,
    submitted_by uuid NOT NULL,
    submitted_at timestamp with time zone DEFAULT now() NOT NULL,
    content_hash bytea NOT NULL,
    acl_hash bytea NOT NULL,
    effective_policy_hash bytea NOT NULL,
    source_revisions_hash bytea NOT NULL,
    distribution_targets_hash bytea NOT NULL,
    CONSTRAINT submissions_submission_no_check CHECK ((submission_no > 0))
);

CREATE TABLE ops.active_pipeline (
    organization_id uuid NOT NULL,
    pipeline_version_id uuid NOT NULL,
    switched_at timestamp with time zone DEFAULT now() NOT NULL,
    switched_by uuid,
    activation_id uuid NOT NULL
);

CREATE VIEW knowledge.v_search_candidates AS
 SELECT ir.id AS index_revision_id,
    kv.id AS knowledge_version_id,
    k.id AS knowledge_id,
    k.organization_id,
    ir.pipeline_version_id
   FROM (((knowledge.knowledge k
     JOIN knowledge.knowledge_versions kv ON ((kv.id = k.active_version_id)))
     JOIN knowledge.index_revisions ir ON ((ir.id = k.active_index_revision_id)))
     JOIN ops.active_pipeline ap ON (((ap.organization_id = k.organization_id) AND (ap.pipeline_version_id = ir.pipeline_version_id))))
  WHERE ((kv.state = 'PUBLISHED'::text) AND ((kv.effective_from IS NULL) OR (kv.effective_from <= now())) AND ((kv.expires_at IS NULL) OR (kv.expires_at > now())) AND ir.ready AND (ir.superseded_at IS NULL));

CREATE VIEW knowledge.v_searchable_chunks AS
 SELECT c.id AS chunk_id,
    c.index_revision_id,
    'KNOWLEDGE_VERSION'::text AS source_kind,
    kv.id AS resource_id,
    kv.id AS knowledge_version_id,
    NULL::uuid AS document_version_id,
    k.organization_id,
    c.acl_id,
    c.search_tsv,
    ir.pipeline_version_id
   FROM ((((knowledge.chunks c
     JOIN knowledge.index_revisions ir ON (((ir.id = c.index_revision_id) AND (ir.source_kind = 'KNOWLEDGE_VERSION'::text))))
     JOIN knowledge.knowledge_versions kv ON ((kv.id = ir.version_id)))
     JOIN knowledge.knowledge k ON (((k.id = kv.knowledge_id) AND (k.active_version_id = kv.id) AND (k.active_index_revision_id = ir.id))))
     JOIN ops.active_pipeline ap ON (((ap.organization_id = k.organization_id) AND (ap.pipeline_version_id = ir.pipeline_version_id))))
  WHERE ((kv.state = 'PUBLISHED'::text) AND ((kv.effective_from IS NULL) OR (kv.effective_from <= now())) AND ((kv.expires_at IS NULL) OR (kv.expires_at > now())) AND ir.ready AND (ir.superseded_at IS NULL))
UNION ALL
 SELECT c.id AS chunk_id,
    c.index_revision_id,
    'DOCUMENT_VERSION'::text AS source_kind,
    d.id AS resource_id,
    NULL::uuid AS knowledge_version_id,
    dv.id AS document_version_id,
    sr.organization_id,
    c.acl_id,
    c.search_tsv,
    ir.pipeline_version_id
   FROM (((((knowledge.chunks c
     JOIN knowledge.index_revisions ir ON (((ir.id = c.index_revision_id) AND (ir.source_kind = 'DOCUMENT_VERSION'::text))))
     JOIN intake.documents d ON (((d.active_index_revision_id = ir.id) AND (d.published_version_id = ir.document_version_id))))
     JOIN intake.document_versions dv ON ((dv.id = d.published_version_id)))
     JOIN iam.secured_resources sr ON ((sr.id = d.id)))
     JOIN ops.active_pipeline ap ON (((ap.organization_id = sr.organization_id) AND (ap.pipeline_version_id = ir.pipeline_version_id))))
  WHERE ((dv.publish_state = 'PUBLISHED'::text) AND (d.disposed_at IS NULL) AND ir.ready AND (ir.superseded_at IS NULL));

CREATE TABLE ops.artifact_edges (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    from_artifact_id uuid NOT NULL,
    from_kind text NOT NULL,
    to_artifact_id uuid NOT NULL,
    to_kind text NOT NULL,
    relation_type text NOT NULL,
    ingestion_run_id uuid,
    pipeline_run_id uuid,
    job_id uuid,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT artifact_edges_check CHECK ((from_artifact_id <> to_artifact_id))
);

CREATE TABLE ops.artifact_relation_rules (
    relation_type text NOT NULL,
    from_kind text NOT NULL,
    to_kind text NOT NULL
);

CREATE TABLE ops.artifacts (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    kind text NOT NULL,
    document_version_id uuid,
    issue_id uuid,
    outcome_id uuid,
    knowledge_version_id uuid,
    index_revision_id uuid,
    distribution_id uuid,
    revision text,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT artifacts_check1 CHECK (((kind = 'DOCUMENT_VERSION'::text) = (document_version_id IS NOT NULL))),
    CONSTRAINT artifacts_check3 CHECK (((kind = 'OUTCOME'::text) = (outcome_id IS NOT NULL))),
    CONSTRAINT artifacts_check4 CHECK (((kind = 'KNOWLEDGE_VERSION'::text) = (knowledge_version_id IS NOT NULL))),
    CONSTRAINT artifacts_check5 CHECK (((kind = 'INDEX_REVISION'::text) = (index_revision_id IS NOT NULL))),
    CONSTRAINT artifacts_check6 CHECK (((kind = 'DISTRIBUTION'::text) = (distribution_id IS NOT NULL))),
    CONSTRAINT artifacts_issue_chk CHECK (((kind = ANY (ARRAY['RAW_ISSUE'::text, 'CLEAN_ISSUE'::text, 'ISSUE'::text])) = (issue_id IS NOT NULL))),
    CONSTRAINT artifacts_kind_check CHECK ((kind = ANY (ARRAY['RAW_ISSUE'::text, 'CLEAN_ISSUE'::text, 'ISSUE'::text, 'DOCUMENT_VERSION'::text, 'OUTCOME'::text, 'KNOWLEDGE_VERSION'::text, 'INDEX_REVISION'::text, 'DISTRIBUTION'::text]))),
    CONSTRAINT artifacts_one_target_chk CHECK ((num_nonnulls(document_version_id, issue_id, outcome_id, knowledge_version_id, index_revision_id, distribution_id) = 1))
);

CREATE TABLE ops.feedback (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    rag_request_id uuid,
    issue_id uuid,
    author_id uuid NOT NULL,
    rating text NOT NULL,
    correction text,
    reason text,
    quality_grade text,
    training_allowed boolean DEFAULT false NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    knowledge_version_id uuid,
    target_kind text,
    reason_code text,
    CONSTRAINT feedback_needs_improvement_chk CHECK (((rating <> 'NEEDS_IMPROVEMENT'::text) OR (knowledge_version_id IS NOT NULL))),
    CONSTRAINT feedback_rating_check CHECK ((rating = ANY (ARRAY['HELPFUL'::text, 'NOT_HELPFUL'::text, 'NEEDS_IMPROVEMENT'::text]))),
    CONSTRAINT feedback_reason_code_check CHECK ((reason_code ~ '^[A-Z][A-Z0-9_]{1,40}$'::text)),
    CONSTRAINT feedback_subject_chk CHECK ((num_nonnulls(rag_request_id, issue_id, knowledge_version_id) >= 1)),
    CONSTRAINT feedback_target_kind_check CHECK ((target_kind = ANY (ARRAY['ANSWER'::text, 'DRAFT'::text, 'CLASSIFICATION'::text, 'KNOWLEDGE_DRAFT'::text])))
);

CREATE TABLE ops.idempotency_keys (
    actor_id uuid NOT NULL,
    operation text NOT NULL,
    idem_key text NOT NULL,
    request_hash bytea NOT NULL,
    state text NOT NULL,
    response_status integer,
    response_ref jsonb,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    expires_at timestamp with time zone NOT NULL,
    CONSTRAINT idempotency_keys_state_check CHECK ((state = ANY (ARRAY['IN_PROGRESS'::text, 'COMPLETED'::text])))
);

CREATE TABLE ops.model_versions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    role text NOT NULL,
    name text NOT NULL,
    local_path text NOT NULL,
    checksum text NOT NULL,
    runtime text NOT NULL,
    quantization text,
    context_limit integer,
    embedding_dim integer,
    license_ref text,
    approved boolean DEFAULT false NOT NULL,
    approved_by uuid,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT model_versions_check CHECK (((role <> 'EMBEDDING'::text) OR (embedding_dim IS NOT NULL))),
    CONSTRAINT model_versions_check1 CHECK (((NOT approved) OR (approved_by IS NOT NULL))),
    CONSTRAINT model_versions_role_check CHECK ((role = ANY (ARRAY['GENERATION'::text, 'EMBEDDING'::text, 'RERANKER'::text, 'CLASSIFIER'::text, 'EVALUATOR'::text])))
);

CREATE TABLE ops.outbox (
    event_id uuid DEFAULT gen_random_uuid() NOT NULL,
    aggregate_type text NOT NULL,
    aggregate_id uuid NOT NULL,
    aggregate_revision bigint NOT NULL,
    event_type text NOT NULL,
    payload jsonb NOT NULL,
    state text DEFAULT 'PENDING'::text NOT NULL,
    attempts integer DEFAULT 0 NOT NULL,
    max_attempts integer DEFAULT 8 NOT NULL,
    available_at timestamp with time zone DEFAULT now() NOT NULL,
    lease_owner text,
    lease_until timestamp with time zone,
    last_error_code text,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    finished_at timestamp with time zone,
    CONSTRAINT outbox_check CHECK (((state <> 'RUNNING'::text) OR (lease_until IS NOT NULL))),
    CONSTRAINT outbox_state_check CHECK ((state = ANY (ARRAY['PENDING'::text, 'RUNNING'::text, 'SUCCEEDED'::text, 'RETRY_WAIT'::text, 'FAILED'::text])))
);

CREATE TABLE ops.pipeline_activations (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    pipeline_version_id uuid NOT NULL,
    previous_pipeline_version_id uuid,
    kind text NOT NULL,
    gate_eval_run_id uuid,
    gate_verdict text GENERATED ALWAYS AS (
CASE
    WHEN (gate_eval_run_id IS NOT NULL) THEN 'PASS'::text
    ELSE NULL::text
END) STORED,
    reason text,
    actor_account_id uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT pipeline_activations_gate_run_chk CHECK (((kind = 'ACTIVATE'::text) = (gate_eval_run_id IS NOT NULL))),
    CONSTRAINT pipeline_activations_kind_check CHECK ((kind = ANY (ARRAY['ACTIVATE'::text, 'ROLLBACK'::text]))),
    CONSTRAINT pipeline_activations_rollback_reason_chk CHECK (((kind <> 'ROLLBACK'::text) OR (COALESCE(length(btrim(reason)), 0) > 0)))
);

CREATE TABLE ops.pipeline_runs (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    pipeline_version_id uuid NOT NULL,
    source_kind text NOT NULL,
    source_id uuid NOT NULL,
    policy_revision bigint,
    idempotency_key text NOT NULL,
    outbox_event_id uuid,
    state text DEFAULT 'PENDING'::text NOT NULL,
    started_at timestamp with time zone,
    finished_at timestamp with time zone,
    error_code text,
    job_id uuid,
    orchestrator text DEFAULT 'OUTBOX'::text NOT NULL,
    orchestrator_run_ref text,
    CONSTRAINT pipeline_runs_airflow_ref_chk CHECK (((orchestrator <> 'AIRFLOW'::text) OR (orchestrator_run_ref IS NOT NULL))),
    CONSTRAINT pipeline_runs_orchestrator_check CHECK ((orchestrator = ANY (ARRAY['OUTBOX'::text, 'AIRFLOW'::text]))),
    CONSTRAINT pipeline_runs_source_kind_check CHECK ((source_kind = ANY (ARRAY['DOCUMENT_VERSION'::text, 'ISSUE'::text, 'KNOWLEDGE_VERSION'::text]))),
    CONSTRAINT pipeline_runs_state_check CHECK ((state = ANY (ARRAY['PENDING'::text, 'RUNNING'::text, 'SUCCEEDED'::text, 'RETRY_WAIT'::text, 'FAILED'::text])))
);

CREATE TABLE ops.pipeline_steps (
    run_id uuid NOT NULL,
    step text NOT NULL,
    attempt integer DEFAULT 1 NOT NULL,
    state text NOT NULL,
    config_hash bytea,
    started_at timestamp with time zone,
    finished_at timestamp with time zone,
    error_code text,
    CONSTRAINT pipeline_steps_state_check CHECK ((state = ANY (ARRAY['PENDING'::text, 'RUNNING'::text, 'SUCCEEDED'::text, 'RETRY_WAIT'::text, 'FAILED'::text, 'SKIPPED'::text, 'QUARANTINED'::text, 'BLOCKED_AUTH'::text]))),
    CONSTRAINT pipeline_steps_step_check CHECK ((step = ANY (ARRAY['SCAN'::text, 'PARSE'::text, 'QUALITY'::text, 'CLEAN'::text, 'CHUNK'::text, 'EMBED'::text, 'WRITE_VECTOR'::text, 'WRITE_KEYWORD'::text, 'VERIFY'::text, 'ACTIVATE'::text, 'DELETE_INDEX'::text])))
);

CREATE TABLE ops.pipeline_versions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    code text NOT NULL,
    parser_config jsonb NOT NULL,
    chunk_config jsonb NOT NULL,
    embedding_model_id uuid NOT NULL,
    reranker_model_id uuid,
    generation_model_id uuid NOT NULL,
    prompt_id text NOT NULL,
    index_namespace text NOT NULL,
    config_hash bytea NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    search_backend text DEFAULT 'PGVECTOR_FTS'::text NOT NULL,
    prompt_version_id uuid,
    CONSTRAINT pipeline_versions_search_backend_check CHECK ((search_backend = ANY (ARRAY['PGVECTOR_FTS'::text, 'OPENSEARCH_EXPERIMENT'::text])))
);

CREATE TABLE ops.prompt_versions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    prompt_key text NOT NULL,
    version integer NOT NULL,
    template_sha256 bytea NOT NULL,
    created_by uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT prompt_versions_template_sha256_check CHECK ((octet_length(template_sha256) = 32)),
    CONSTRAINT prompt_versions_version_check CHECK ((version > 0))
);

CREATE TABLE ops.rag_request_acls (
    rag_request_id uuid NOT NULL,
    acl_id uuid NOT NULL
);

CREATE TABLE ops.rag_request_sources (
    request_id uuid NOT NULL,
    stage text NOT NULL,
    chunk_id uuid NOT NULL,
    index_revision_id uuid NOT NULL,
    rank integer NOT NULL,
    score real,
    citation_key text,
    keyword_rank integer,
    vector_rank integer,
    graph_hops smallint,
    CONSTRAINT rag_request_sources_graph_hops_check CHECK (((graph_hops IS NULL) OR ((graph_hops >= 1) AND (graph_hops <= 3)))),
    CONSTRAINT rag_request_sources_stage_check CHECK ((stage = ANY (ARRAY['RETRIEVED'::text, 'RERANKED'::text, 'CONTEXT'::text, 'CITED'::text])))
);

CREATE TABLE ops.rag_requests (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organization_id uuid NOT NULL,
    actor_id uuid NOT NULL,
    issue_id uuid,
    policy_epoch bigint NOT NULL,
    pipeline_version_id uuid NOT NULL,
    model_version_id uuid,
    status text NOT NULL,
    question_hash bytea,
    latency_ms integer,
    token_usage jsonb,
    processing_location text DEFAULT 'INTERNAL'::text NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    prompt_version_id uuid,
    retrieval_config_hash bytea,
    outcome_reason text,
    retrieval_config text,
    filter_acl_count integer,
    stage_ms jsonb,
    generation_mode text,
    flags text[],
    CONSTRAINT rag_requests_outcome_reason_check CHECK ((outcome_reason = ANY (ARRAY['NO_EVIDENCE'::text, 'ALL_FILTERED'::text, 'POLICY_BLOCKED'::text, 'INJECTION_SUSPECTED'::text, 'OUTPUT_BLOCKED'::text, 'MODEL_ERROR'::text, 'TIMEOUT'::text, 'ACL_CHANGED'::text]))),
    CONSTRAINT rag_requests_processing_location_check CHECK ((processing_location = 'INTERNAL'::text)),
    CONSTRAINT rag_requests_status_check CHECK ((status = ANY (ARRAY['ANSWERED'::text, 'NO_EVIDENCE'::text, 'AI_UNAVAILABLE'::text, 'CITATION_FAILED'::text, 'DENIED'::text, 'TIMEOUT'::text, 'FAILED'::text])))
);

CREATE TABLE ops.scheduled_locks (
    name character varying(64) NOT NULL,
    lock_until timestamp with time zone NOT NULL,
    locked_at timestamp with time zone NOT NULL,
    locked_by character varying(255) NOT NULL
);

ALTER TABLE ONLY audit.audit_events ATTACH PARTITION audit.audit_events_default DEFAULT;

INSERT INTO iam.permission_levels VALUES ('VIEW', 1, 'FOLDER', 'READ');
INSERT INTO iam.permission_levels VALUES ('VIEW', 1, 'FOLDER', 'SEARCH');
INSERT INTO iam.permission_levels VALUES ('DOWNLOAD', 2, 'FOLDER', 'READ');
INSERT INTO iam.permission_levels VALUES ('DOWNLOAD', 2, 'FOLDER', 'SEARCH');
INSERT INTO iam.permission_levels VALUES ('DOWNLOAD', 2, 'FOLDER', 'DOWNLOAD');
INSERT INTO iam.permission_levels VALUES ('EDIT', 3, 'FOLDER', 'READ');
INSERT INTO iam.permission_levels VALUES ('EDIT', 3, 'FOLDER', 'SEARCH');
INSERT INTO iam.permission_levels VALUES ('EDIT', 3, 'FOLDER', 'DOWNLOAD');
INSERT INTO iam.permission_levels VALUES ('EDIT', 3, 'FOLDER', 'WRITE');
INSERT INTO iam.permission_levels VALUES ('EDIT', 3, 'FOLDER', 'DOCUMENT_UPLOAD');
INSERT INTO iam.permission_levels VALUES ('MANAGE', 4, 'FOLDER', 'READ');
INSERT INTO iam.permission_levels VALUES ('MANAGE', 4, 'FOLDER', 'SEARCH');
INSERT INTO iam.permission_levels VALUES ('MANAGE', 4, 'FOLDER', 'DOWNLOAD');
INSERT INTO iam.permission_levels VALUES ('MANAGE', 4, 'FOLDER', 'WRITE');
INSERT INTO iam.permission_levels VALUES ('MANAGE', 4, 'FOLDER', 'DOCUMENT_UPLOAD');
INSERT INTO iam.permission_levels VALUES ('MANAGE', 4, 'FOLDER', 'DOCUMENT_MANAGE');
INSERT INTO iam.permission_levels VALUES ('MANAGE', 4, 'FOLDER', 'MANAGE_ACL');
INSERT INTO iam.permission_levels VALUES ('VIEW', 1, 'DOCUMENT', 'READ');
INSERT INTO iam.permission_levels VALUES ('VIEW', 1, 'DOCUMENT', 'SEARCH');
INSERT INTO iam.permission_levels VALUES ('DOWNLOAD', 2, 'DOCUMENT', 'READ');
INSERT INTO iam.permission_levels VALUES ('DOWNLOAD', 2, 'DOCUMENT', 'SEARCH');
INSERT INTO iam.permission_levels VALUES ('DOWNLOAD', 2, 'DOCUMENT', 'DOWNLOAD');
INSERT INTO iam.permission_levels VALUES ('EDIT', 3, 'DOCUMENT', 'READ');
INSERT INTO iam.permission_levels VALUES ('EDIT', 3, 'DOCUMENT', 'SEARCH');
INSERT INTO iam.permission_levels VALUES ('EDIT', 3, 'DOCUMENT', 'DOWNLOAD');
INSERT INTO iam.permission_levels VALUES ('EDIT', 3, 'DOCUMENT', 'WRITE');
INSERT INTO iam.permission_levels VALUES ('EDIT', 3, 'DOCUMENT', 'DOCUMENT_UPLOAD');
INSERT INTO iam.permission_levels VALUES ('MANAGE', 4, 'DOCUMENT', 'READ');
INSERT INTO iam.permission_levels VALUES ('MANAGE', 4, 'DOCUMENT', 'SEARCH');
INSERT INTO iam.permission_levels VALUES ('MANAGE', 4, 'DOCUMENT', 'DOWNLOAD');
INSERT INTO iam.permission_levels VALUES ('MANAGE', 4, 'DOCUMENT', 'WRITE');
INSERT INTO iam.permission_levels VALUES ('MANAGE', 4, 'DOCUMENT', 'DOCUMENT_UPLOAD');
INSERT INTO iam.permission_levels VALUES ('MANAGE', 4, 'DOCUMENT', 'DOCUMENT_MANAGE');
INSERT INTO iam.permission_levels VALUES ('MANAGE', 4, 'DOCUMENT', 'MANAGE_ACL');

INSERT INTO iam.permissions VALUES ('READ');
INSERT INTO iam.permissions VALUES ('READ_RAW');
INSERT INTO iam.permissions VALUES ('SEARCH');
INSERT INTO iam.permissions VALUES ('CREATE');
INSERT INTO iam.permissions VALUES ('WRITE');
INSERT INTO iam.permissions VALUES ('COMMENT');
INSERT INTO iam.permissions VALUES ('DECIDE');
INSERT INTO iam.permissions VALUES ('VERIFY');
INSERT INTO iam.permissions VALUES ('SUBMIT');
INSERT INTO iam.permissions VALUES ('REVIEW');
INSERT INTO iam.permissions VALUES ('RETURN');
INSERT INTO iam.permissions VALUES ('APPROVE');
INSERT INTO iam.permissions VALUES ('PUBLISH');
INSERT INTO iam.permissions VALUES ('DISTRIBUTE');
INSERT INTO iam.permissions VALUES ('ACKNOWLEDGE');
INSERT INTO iam.permissions VALUES ('RETIRE');
INSERT INTO iam.permissions VALUES ('MANAGE_ACL');
INSERT INTO iam.permissions VALUES ('MANAGE_IDENTITY');
INSERT INTO iam.permissions VALUES ('MANAGE_POLICY');
INSERT INTO iam.permissions VALUES ('VIEW_AUDIT');
INSERT INTO iam.permissions VALUES ('MANAGE_CONNECTOR');
INSERT INTO iam.permissions VALUES ('RUN_INGESTION');
INSERT INTO iam.permissions VALUES ('PROCESS_CLEAN');
INSERT INTO iam.permissions VALUES ('RUN_AI_ANALYSIS');
INSERT INTO iam.permissions VALUES ('RETRY_JOB');
INSERT INTO iam.permissions VALUES ('VOICE_INTAKE_CREATE');
INSERT INTO iam.permissions VALUES ('VOICE_INTAKE_IMPORT');
INSERT INTO iam.permissions VALUES ('VOICE_TRIAGE');
INSERT INTO iam.permissions VALUES ('DOCUMENT_UPLOAD');
INSERT INTO iam.permissions VALUES ('DOCUMENT_MANAGE');
INSERT INTO iam.permissions VALUES ('DOWNLOAD');
INSERT INTO iam.permissions VALUES ('EMERGENCY_ACCESS_REQUEST');
INSERT INTO iam.permissions VALUES ('EMERGENCY_ACCESS_APPROVE');
INSERT INTO iam.permissions VALUES ('MANAGE_PIPELINE');

INSERT INTO ops.artifact_relation_rules VALUES ('CLEANED_TO', 'RAW_VOICE', 'CLEAN_VOICE');
INSERT INTO ops.artifact_relation_rules VALUES ('LINKED_TO', 'CLEAN_VOICE', 'CASE');
INSERT INTO ops.artifact_relation_rules VALUES ('RESULTED_IN', 'CASE', 'OUTCOME');
INSERT INTO ops.artifact_relation_rules VALUES ('DERIVED_TO', 'OUTCOME', 'KNOWLEDGE_VERSION');
INSERT INTO ops.artifact_relation_rules VALUES ('DERIVED_TO', 'DOCUMENT_VERSION', 'KNOWLEDGE_VERSION');
INSERT INTO ops.artifact_relation_rules VALUES ('INDEXED_AS', 'KNOWLEDGE_VERSION', 'INDEX_REVISION');
INSERT INTO ops.artifact_relation_rules VALUES ('DISTRIBUTED_AS', 'KNOWLEDGE_VERSION', 'DISTRIBUTION');
INSERT INTO ops.artifact_relation_rules VALUES ('SUPERSEDED_BY', 'KNOWLEDGE_VERSION', 'KNOWLEDGE_VERSION');
INSERT INTO ops.artifact_relation_rules VALUES ('CLEANED_TO', 'RAW_ISSUE', 'CLEAN_ISSUE');
INSERT INTO ops.artifact_relation_rules VALUES ('LINKED_TO', 'CLEAN_ISSUE', 'ISSUE');
INSERT INTO ops.artifact_relation_rules VALUES ('RESULTED_IN', 'ISSUE', 'OUTCOME');

SELECT pg_catalog.setval('casework.case_assignments_id_seq', 1, false);

SELECT pg_catalog.setval('casework.case_state_transitions_id_seq', 1, false);

SELECT pg_catalog.setval('casework.issues_issue_no_seq', 1, false);

ALTER TABLE ONLY audit.audit_events
    ADD CONSTRAINT audit_events_pkey PRIMARY KEY (id, occurred_at);

ALTER TABLE ONLY audit.audit_events_default
    ADD CONSTRAINT audit_events_default_pkey PRIMARY KEY (id, occurred_at);

ALTER TABLE ONLY casework.actions
    ADD CONSTRAINT actions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY casework.ai_analyses
    ADD CONSTRAINT ai_analyses_pkey PRIMARY KEY (id);

ALTER TABLE ONLY casework.issue_assignments
    ADD CONSTRAINT case_assignments_pkey PRIMARY KEY (id);

ALTER TABLE ONLY casework.issue_department_task_transitions
    ADD CONSTRAINT case_department_task_transitions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY casework.issue_department_tasks
    ADD CONSTRAINT case_department_tasks_id_case_id_department_id_key UNIQUE (id, issue_id, department_id);

ALTER TABLE ONLY casework.issue_department_tasks
    ADD CONSTRAINT case_department_tasks_id_case_id_key UNIQUE (id, issue_id);

ALTER TABLE ONLY casework.issue_department_tasks
    ADD CONSTRAINT case_department_tasks_pkey PRIMARY KEY (id);

ALTER TABLE ONLY casework.issue_references
    ADD CONSTRAINT case_references_case_id_department_task_id_document_version_key UNIQUE NULLS NOT DISTINCT (issue_id, department_task_id, document_version_id, knowledge_version_id, usage_type);

ALTER TABLE ONLY casework.issue_references
    ADD CONSTRAINT case_references_pkey PRIMARY KEY (id);

ALTER TABLE ONLY casework.issue_state_transitions
    ADD CONSTRAINT case_state_transitions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT cases_id_org_uq UNIQUE (id, organization_id);

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT cases_pkey PRIMARY KEY (id);

ALTER TABLE ONLY casework.decision_opinions
    ADD CONSTRAINT decision_opinions_pkey PRIMARY KEY (decision_id, opinion_id, opinion_revision_no);

ALTER TABLE ONLY casework.human_decisions
    ADD CONSTRAINT human_decisions_case_id_revision_no_key UNIQUE (issue_id, revision_no);

ALTER TABLE ONLY casework.human_decisions
    ADD CONSTRAINT human_decisions_id_case_id_key UNIQUE (id, issue_id);

ALTER TABLE ONLY casework.human_decisions
    ADD CONSTRAINT human_decisions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY casework.issue_id_map
    ADD CONSTRAINT issue_id_map_pkey PRIMARY KEY (voice_id);

ALTER TABLE ONLY casework.issue_links
    ADD CONSTRAINT issue_links_pkey PRIMARY KEY (id);

ALTER TABLE casework.issues
    ADD CONSTRAINT issues_intake_required_chk CHECK (((received_department_id IS NOT NULL) AND (received_at IS NOT NULL) AND (channel IS NOT NULL) AND (kind IS NOT NULL) AND (dedup_key IS NOT NULL) AND (raw_blob_key IS NOT NULL) AND (pii_status IS NOT NULL) AND (created_by IS NOT NULL))) NOT VALID;

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT issues_issue_no_uq UNIQUE (issue_no);

ALTER TABLE ONLY casework.knowledge_candidate_issues
    ADD CONSTRAINT knowledge_candidate_cases_pkey PRIMARY KEY (candidate_id, issue_id);

ALTER TABLE ONLY casework.knowledge_candidates
    ADD CONSTRAINT knowledge_candidates_pkey PRIMARY KEY (id);

ALTER TABLE ONLY casework.opinion_revisions
    ADD CONSTRAINT opinion_revisions_pkey PRIMARY KEY (opinion_id, revision_no);

ALTER TABLE ONLY casework.opinions
    ADD CONSTRAINT opinions_id_case_id_key UNIQUE (id, issue_id);

ALTER TABLE ONLY casework.opinions
    ADD CONSTRAINT opinions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY casework.outcome_evidence
    ADD CONSTRAINT outcome_evidence_pkey PRIMARY KEY (id);

ALTER TABLE ONLY casework.outcomes
    ADD CONSTRAINT outcomes_id_case_id_key UNIQUE (id, issue_id);

ALTER TABLE ONLY casework.outcomes
    ADD CONSTRAINT outcomes_pkey PRIMARY KEY (id);

ALTER TABLE ONLY distribution.distribution_deliveries
    ADD CONSTRAINT distribution_deliveries_pkey PRIMARY KEY (distribution_id, user_id);

ALTER TABLE ONLY distribution.distribution_resolution_departments
    ADD CONSTRAINT distribution_resolution_departments_pkey PRIMARY KEY (distribution_id, department_id);

ALTER TABLE ONLY distribution.distribution_resolutions
    ADD CONSTRAINT distribution_resolutions_pkey PRIMARY KEY (distribution_id);

ALTER TABLE ONLY distribution.distribution_state_transitions
    ADD CONSTRAINT distribution_state_transitions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY distribution.distribution_targets
    ADD CONSTRAINT distribution_targets_pkey PRIMARY KEY (distribution_id, department_id);

ALTER TABLE ONLY distribution.distributions
    ADD CONSTRAINT distributions_id_version_uq UNIQUE (id, version_id);

ALTER TABLE ONLY distribution.distributions
    ADD CONSTRAINT distributions_idempotency_key_key UNIQUE (idempotency_key);

ALTER TABLE distribution.distributions
    ADD CONSTRAINT distributions_manual_reason_chk CHECK (((trigger <> 'MANUAL'::text) OR (COALESCE(length(btrim(reason)), 0) > 0))) NOT VALID;

ALTER TABLE ONLY distribution.distributions
    ADD CONSTRAINT distributions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY distribution.receipt_bases
    ADD CONSTRAINT receipt_bases_pkey PRIMARY KEY (distribution_id, user_id, assignment_id);

ALTER TABLE ONLY distribution.receipts
    ADD CONSTRAINT receipts_pkey PRIMARY KEY (distribution_id, user_id);

ALTER TABLE ONLY distribution.receipts
    ADD CONSTRAINT receipts_version_user_uq UNIQUE (version_id, user_id);

ALTER TABLE ONLY eval.eval_item_sources
    ADD CONSTRAINT eval_item_sources_pkey PRIMARY KEY (eval_item_id, feedback_id);

ALTER TABLE ONLY eval.eval_items
    ADD CONSTRAINT eval_items_pkey PRIMARY KEY (id);

ALTER TABLE ONLY eval.eval_runs
    ADD CONSTRAINT eval_runs_gate_ref_uq UNIQUE (id, pipeline_version_id, verdict);

ALTER TABLE ONLY eval.eval_runs
    ADD CONSTRAINT eval_runs_pkey PRIMARY KEY (id);

ALTER TABLE ONLY eval.eval_sets
    ADD CONSTRAINT eval_sets_pkey PRIMARY KEY (id);

ALTER TABLE ONLY eval.eval_sets
    ADD CONSTRAINT eval_sets_task_split_version_key UNIQUE (task, split, version);

ALTER TABLE ONLY iam.account_credentials
    ADD CONSTRAINT account_credentials_pkey PRIMARY KEY (account_id, credential_type);

ALTER TABLE ONLY iam.aces
    ADD CONSTRAINT aces_acl_id_principal_id_action_effect_valid_from_expires_a_key UNIQUE NULLS NOT DISTINCT (acl_id, principal_id, action, effect, valid_from, expires_at);

ALTER TABLE ONLY iam.acls
    ADD CONSTRAINT acls_organization_id_canonical_hash_key UNIQUE (organization_id, canonical_hash);

ALTER TABLE ONLY iam.acls
    ADD CONSTRAINT acls_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.assignment_scope_grants
    ADD CONSTRAINT assignment_scope_grants_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.assignments
    ADD CONSTRAINT assignments_employment_id_tstzrange_excl EXCLUDE USING gist (employment_id WITH =, tstzrange(valid_from, valid_to) WITH &&) WHERE ((assignment_type = 'PRIMARY'::text));

ALTER TABLE ONLY iam.assignments
    ADD CONSTRAINT assignments_id_department_id_key UNIQUE (id, department_id);

ALTER TABLE ONLY iam.assignments
    ADD CONSTRAINT assignments_id_employment_id_key UNIQUE (id, employment_id);

ALTER TABLE ONLY iam.assignments
    ADD CONSTRAINT assignments_id_organization_id_key UNIQUE (id, organization_id);

ALTER TABLE ONLY iam.assignments
    ADD CONSTRAINT assignments_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.customers
    ADD CONSTRAINT customers_id_organization_id_key UNIQUE (id, organization_id);

ALTER TABLE ONLY iam.customers
    ADD CONSTRAINT customers_organization_id_code_key UNIQUE (organization_id, code);

ALTER TABLE ONLY iam.customers
    ADD CONSTRAINT customers_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.department_successions
    ADD CONSTRAINT department_successions_pkey PRIMARY KEY (event_id, from_department_id, to_department_id);

ALTER TABLE ONLY iam.departments
    ADD CONSTRAINT departments_id_organization_id_key UNIQUE (id, organization_id);

ALTER TABLE ONLY iam.departments
    ADD CONSTRAINT departments_organization_id_name_key UNIQUE (organization_id, name);

ALTER TABLE ONLY iam.departments
    ADD CONSTRAINT departments_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.emergency_access_grants
    ADD CONSTRAINT emergency_access_grants_id_organization_id_key UNIQUE (id, organization_id);

ALTER TABLE ONLY iam.emergency_access_grants
    ADD CONSTRAINT emergency_access_grants_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.employments
    ADD CONSTRAINT employments_id_organization_id_key UNIQUE (id, organization_id);

ALTER TABLE ONLY iam.employments
    ADD CONSTRAINT employments_organization_id_employee_no_key UNIQUE (organization_id, employee_no);

ALTER TABLE ONLY iam.employments
    ADD CONSTRAINT employments_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.external_identities
    ADD CONSTRAINT external_identities_issuer_subject_key UNIQUE (issuer, subject);

ALTER TABLE ONLY iam.external_identities
    ADD CONSTRAINT external_identities_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.group_memberships
    ADD CONSTRAINT group_memberships_assignment_id_group_id_tstzrange_excl EXCLUDE USING gist (assignment_id WITH =, group_id WITH =, tstzrange(valid_from, valid_to) WITH &&);

ALTER TABLE ONLY iam.groups
    ADD CONSTRAINT groups_id_org_uq UNIQUE (id, organization_id);

ALTER TABLE ONLY iam.groups
    ADD CONSTRAINT groups_organization_id_name_key UNIQUE (organization_id, name);

ALTER TABLE ONLY iam.groups
    ADD CONSTRAINT groups_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.http_sessions_attributes
    ADD CONSTRAINT http_sessions_attributes_pk PRIMARY KEY (session_primary_id, attribute_name);

ALTER TABLE ONLY iam.http_sessions
    ADD CONSTRAINT http_sessions_pk PRIMARY KEY (primary_id);

ALTER TABLE ONLY iam.login_attempts
    ADD CONSTRAINT login_attempts_pkey PRIMARY KEY (organization_id, subject_hash);

ALTER TABLE ONLY iam.memberships
    ADD CONSTRAINT memberships_user_id_principal_id_tstzrange_excl EXCLUDE USING gist (user_id WITH =, principal_id WITH =, tstzrange(valid_from, expires_at) WITH &&);

ALTER TABLE ONLY iam.no_reader_alerts
    ADD CONSTRAINT no_reader_alerts_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.org_change_approvals
    ADD CONSTRAINT org_change_approvals_event_id_approval_kind_key UNIQUE (event_id, approval_kind);

ALTER TABLE ONLY iam.org_change_approvals
    ADD CONSTRAINT org_change_approvals_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.org_change_events
    ADD CONSTRAINT org_change_events_id_organization_id_key UNIQUE (id, organization_id);

ALTER TABLE ONLY iam.org_change_events
    ADD CONSTRAINT org_change_events_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.org_sync_runs
    ADD CONSTRAINT org_sync_runs_id_org_uq UNIQUE (id, organization_id);

ALTER TABLE ONLY iam.org_sync_runs
    ADD CONSTRAINT org_sync_runs_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.org_sync_settings
    ADD CONSTRAINT org_sync_settings_pkey PRIMARY KEY (organization_id);

ALTER TABLE ONLY iam.org_sync_staging
    ADD CONSTRAINT org_sync_staging_pkey PRIMARY KEY (run_id, record_type, external_key);

ALTER TABLE ONLY iam.organizations
    ADD CONSTRAINT organizations_external_key_key UNIQUE (external_key);

ALTER TABLE ONLY iam.organizations
    ADD CONSTRAINT organizations_name_key UNIQUE (name);

ALTER TABLE ONLY iam.organizations
    ADD CONSTRAINT organizations_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.permission_levels
    ADD CONSTRAINT permission_levels_pkey PRIMARY KEY (level, resource_type, permission_code);

ALTER TABLE ONLY iam.permissions
    ADD CONSTRAINT permissions_pkey PRIMARY KEY (code);

ALTER TABLE ONLY iam.persons
    ADD CONSTRAINT persons_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.policy_change_approvals
    ADD CONSTRAINT policy_change_approvals_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.policy_change_approvals
    ADD CONSTRAINT policy_change_approvals_request_id_approval_kind_source_res_key UNIQUE NULLS NOT DISTINCT (request_id, approval_kind, source_resource_id, approver_id);

ALTER TABLE ONLY iam.policy_change_requests
    ADD CONSTRAINT policy_change_requests_id_org_uq UNIQUE (id, organization_id);

ALTER TABLE ONLY iam.policy_change_requests
    ADD CONSTRAINT policy_change_requests_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.policy_epoch
    ADD CONSTRAINT policy_epoch_pkey PRIMARY KEY (organization_id);

ALTER TABLE ONLY iam.policy_settings
    ADD CONSTRAINT policy_settings_pkey PRIMARY KEY (organization_id);

ALTER TABLE ONLY iam.policy_template_entries
    ADD CONSTRAINT policy_template_entries_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.policy_template_entries
    ADD CONSTRAINT policy_template_entries_template_id_subject_kind_principal__key UNIQUE NULLS NOT DISTINCT (template_id, subject_kind, principal_id, action, effect);

ALTER TABLE ONLY iam.policy_templates
    ADD CONSTRAINT policy_templates_id_organization_id_revision_key UNIQUE (id, organization_id, revision);

ALTER TABLE ONLY iam.policy_templates
    ADD CONSTRAINT policy_templates_organization_id_department_id_resource_typ_key UNIQUE NULLS NOT DISTINCT (organization_id, department_id, resource_type, classification_level, revision);

ALTER TABLE ONLY iam.policy_templates
    ADD CONSTRAINT policy_templates_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.principals
    ADD CONSTRAINT principals_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.projects
    ADD CONSTRAINT projects_id_org_uq UNIQUE (id, organization_id);

ALTER TABLE ONLY iam.projects
    ADD CONSTRAINT projects_organization_id_code_key UNIQUE (organization_id, code);

ALTER TABLE ONLY iam.projects
    ADD CONSTRAINT projects_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.resource_dependencies
    ADD CONSTRAINT resource_dependencies_pkey PRIMARY KEY (resource_id, depends_on_resource_id, required_action);

ALTER TABLE ONLY iam.resource_dependency_closure
    ADD CONSTRAINT resource_dependency_closure_pkey PRIMARY KEY (resource_id, source_resource_id, action);

ALTER TABLE ONLY iam.resource_policies
    ADD CONSTRAINT resource_policies_pkey PRIMARY KEY (resource_id);

ALTER TABLE ONLY iam.resource_policy_paths
    ADD CONSTRAINT resource_policy_paths_pkey PRIMARY KEY (resource_id, ancestor_resource_id);

ALTER TABLE ONLY iam.resource_scope_values
    ADD CONSTRAINT resource_scope_values_resource_id_dimension_department_id_c_key UNIQUE NULLS NOT DISTINCT (resource_id, dimension, department_id, customer_id, project_id);

ALTER TABLE ONLY iam.role_bindings
    ADD CONSTRAINT role_bindings_assignment_id_role_id_tstzrange_excl EXCLUDE USING gist (assignment_id WITH =, role_id WITH =, tstzrange(valid_from, valid_to) WITH &&) WHERE ((status <> 'REVOKED'::text));

ALTER TABLE ONLY iam.role_bindings
    ADD CONSTRAINT role_bindings_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.role_permissions
    ADD CONSTRAINT role_permissions_pkey PRIMARY KEY (role_id, permission_code);

ALTER TABLE ONLY iam.roles
    ADD CONSTRAINT roles_code_key UNIQUE (code);

ALTER TABLE ONLY iam.roles
    ADD CONSTRAINT roles_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.scope_grants
    ADD CONSTRAINT scope_grants_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.secured_resources
    ADD CONSTRAINT secured_resources_id_org_uq UNIQUE (id, organization_id);

ALTER TABLE ONLY iam.secured_resources
    ADD CONSTRAINT secured_resources_id_resource_type_key UNIQUE (id, resource_type);

ALTER TABLE ONLY iam.secured_resources
    ADD CONSTRAINT secured_resources_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.service_accounts
    ADD CONSTRAINT service_accounts_id_organization_id_key UNIQUE (id, organization_id);

ALTER TABLE ONLY iam.service_accounts
    ADD CONSTRAINT service_accounts_organization_id_code_key UNIQUE (organization_id, code);

ALTER TABLE ONLY iam.service_accounts
    ADD CONSTRAINT service_accounts_pkey PRIMARY KEY (id);

ALTER TABLE ONLY iam.session_contexts
    ADD CONSTRAINT session_contexts_pkey PRIMARY KEY (session_id);

ALTER TABLE ONLY iam.succession_items
    ADD CONSTRAINT succession_items_pkey PRIMARY KEY (event_id, resource_id);

ALTER TABLE ONLY iam.user_roles
    ADD CONSTRAINT user_roles_user_id_role_id_tstzrange_excl EXCLUDE USING gist (user_id WITH =, role_id WITH =, tstzrange(valid_from, expires_at) WITH &&);

ALTER TABLE ONLY iam.users
    ADD CONSTRAINT users_id_organization_id_key UNIQUE (id, organization_id);

ALTER TABLE ONLY iam.users
    ADD CONSTRAINT users_id_person_uq UNIQUE (id, person_id);

ALTER TABLE ONLY iam.users
    ADD CONSTRAINT users_pkey PRIMARY KEY (id);

ALTER TABLE ONLY ingestion.connector_scope_values
    ADD CONSTRAINT connector_scope_values_connector_id_dimension_customer_id_p_key UNIQUE NULLS NOT DISTINCT (connector_id, dimension, customer_id, project_id);

ALTER TABLE ONLY ingestion.ingestion_connectors
    ADD CONSTRAINT ingestion_connectors_id_organization_id_key UNIQUE (id, organization_id);

ALTER TABLE ONLY ingestion.ingestion_connectors
    ADD CONSTRAINT ingestion_connectors_organization_id_name_key UNIQUE (organization_id, name);

ALTER TABLE ONLY ingestion.ingestion_connectors
    ADD CONSTRAINT ingestion_connectors_pkey PRIMARY KEY (id);

ALTER TABLE ONLY ingestion.ingestion_runs
    ADD CONSTRAINT ingestion_runs_idempotency_key_key UNIQUE (idempotency_key);

ALTER TABLE ONLY ingestion.ingestion_runs
    ADD CONSTRAINT ingestion_runs_job_id_key UNIQUE (job_id);

ALTER TABLE ONLY ingestion.ingestion_runs
    ADD CONSTRAINT ingestion_runs_pkey PRIMARY KEY (id);

ALTER TABLE ONLY ingestion.ingestion_steps
    ADD CONSTRAINT ingestion_steps_pkey PRIMARY KEY (id);

ALTER TABLE ONLY ingestion.ingestion_steps
    ADD CONSTRAINT ingestion_steps_run_id_step_item_key_voice_id_attempt_key UNIQUE NULLS NOT DISTINCT (run_id, step, item_key, issue_id, attempt);

ALTER TABLE ONLY ingestion.job_authorization_actions
    ADD CONSTRAINT job_authorization_actions_pkey PRIMARY KEY (authorization_id, action);

ALTER TABLE ONLY ingestion.job_authorizations
    ADD CONSTRAINT job_authorizations_id_job_id_service_account_id_key UNIQUE (id, job_id, service_account_id);

ALTER TABLE ONLY ingestion.job_authorizations
    ADD CONSTRAINT job_authorizations_pkey PRIMARY KEY (id);

ALTER TABLE ONLY intake.blobs
    ADD CONSTRAINT blobs_pkey PRIMARY KEY (blob_key);

ALTER TABLE ONLY intake.data_provenance
    ADD CONSTRAINT data_provenance_pkey PRIMARY KEY (id);

ALTER TABLE ONLY intake.document_folders
    ADD CONSTRAINT document_folders_id_owner_department_id_key UNIQUE (id, owner_department_id);

ALTER TABLE ONLY intake.document_folders
    ADD CONSTRAINT document_folders_id_owner_department_id_organization_id_key UNIQUE (id, owner_department_id, organization_id);

ALTER TABLE ONLY intake.document_folders
    ADD CONSTRAINT document_folders_pkey PRIMARY KEY (id);

ALTER TABLE ONLY intake.document_versions
    ADD CONSTRAINT document_versions_document_id_version_no_key UNIQUE (document_id, version_no);

ALTER TABLE ONLY intake.document_versions
    ADD CONSTRAINT document_versions_document_sha256_uq UNIQUE (document_id, sha256);

ALTER TABLE ONLY intake.document_versions
    ADD CONSTRAINT document_versions_id_document_id_key UNIQUE (id, document_id);

ALTER TABLE ONLY intake.document_versions
    ADD CONSTRAINT document_versions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY intake.documents
    ADD CONSTRAINT documents_pkey PRIMARY KEY (id);

ALTER TABLE ONLY intake.source_datasets
    ADD CONSTRAINT source_datasets_pkey PRIMARY KEY (id);

ALTER TABLE ONLY knowledge.approval_line_steps
    ADD CONSTRAINT approval_line_steps_id_line_id_key UNIQUE (id, line_id);

ALTER TABLE ONLY knowledge.approval_line_steps
    ADD CONSTRAINT approval_line_steps_pkey PRIMARY KEY (id);

ALTER TABLE ONLY knowledge.approval_lines
    ADD CONSTRAINT approval_lines_id_organization_id_key UNIQUE (id, organization_id);

ALTER TABLE ONLY knowledge.approval_lines
    ADD CONSTRAINT approval_lines_pkey PRIMARY KEY (id);

ALTER TABLE ONLY knowledge.approval_lines
    ADD CONSTRAINT approval_lines_version_id_line_no_key UNIQUE (version_id, line_no);

ALTER TABLE ONLY knowledge.approval_step_decisions
    ADD CONSTRAINT approval_step_decisions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY knowledge.approval_step_decisions
    ADD CONSTRAINT approval_step_decisions_step_id_key UNIQUE (step_id);

ALTER TABLE ONLY knowledge.issue_draft_origins
    ADD CONSTRAINT case_draft_origins_pkey PRIMARY KEY (issue_id);

ALTER TABLE ONLY knowledge.issue_draft_origins
    ADD CONSTRAINT case_draft_origins_version_id_key UNIQUE (version_id);

ALTER TABLE ONLY knowledge.chunk_embeddings
    ADD CONSTRAINT chunk_embeddings_pkey PRIMARY KEY (chunk_id, embedding_model_version_id);

ALTER TABLE ONLY knowledge.chunks
    ADD CONSTRAINT chunks_index_revision_id_ordinal_key UNIQUE (index_revision_id, ordinal);

ALTER TABLE ONLY knowledge.chunks
    ADD CONSTRAINT chunks_pkey PRIMARY KEY (id);

ALTER TABLE ONLY knowledge.graph_entities
    ADD CONSTRAINT graph_entities_organization_id_entity_type_name_key_key UNIQUE (organization_id, entity_type, name_key);

ALTER TABLE ONLY knowledge.graph_entities
    ADD CONSTRAINT graph_entities_pkey PRIMARY KEY (id);

ALTER TABLE ONLY knowledge.graph_extractions
    ADD CONSTRAINT graph_extractions_pkey PRIMARY KEY (index_revision_id);

ALTER TABLE ONLY knowledge.graph_mentions
    ADD CONSTRAINT graph_mentions_pkey PRIMARY KEY (index_revision_id, entity_id);

ALTER TABLE ONLY knowledge.graph_relations
    ADD CONSTRAINT graph_relations_index_revision_id_from_entity_id_to_entity__key UNIQUE (index_revision_id, from_entity_id, to_entity_id, relation_type);

ALTER TABLE ONLY knowledge.graph_relations
    ADD CONSTRAINT graph_relations_pkey PRIMARY KEY (id);

ALTER TABLE ONLY knowledge.index_revisions
    ADD CONSTRAINT index_revisions_document_ptr_uq UNIQUE (id, document_version_id);

ALTER TABLE ONLY knowledge.index_revisions
    ADD CONSTRAINT index_revisions_document_uq UNIQUE (document_version_id, pipeline_version_id, policy_revision);

ALTER TABLE ONLY knowledge.index_revisions
    ADD CONSTRAINT index_revisions_id_version_id_key UNIQUE (id, version_id);

ALTER TABLE ONLY knowledge.index_revisions
    ADD CONSTRAINT index_revisions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY knowledge.index_revisions
    ADD CONSTRAINT index_revisions_version_id_pipeline_version_id_policy_revis_key UNIQUE (version_id, pipeline_version_id, policy_revision);

ALTER TABLE ONLY knowledge.knowledge
    ADD CONSTRAINT knowledge_pkey PRIMARY KEY (id);

ALTER TABLE ONLY knowledge.knowledge_reuse
    ADD CONSTRAINT knowledge_reuse_idempotency_key_key UNIQUE (idempotency_key);

ALTER TABLE ONLY knowledge.knowledge_reuse
    ADD CONSTRAINT knowledge_reuse_pkey PRIMARY KEY (id);

ALTER TABLE ONLY knowledge.knowledge_sources
    ADD CONSTRAINT knowledge_sources_pkey PRIMARY KEY (id);

ALTER TABLE ONLY knowledge.knowledge_version_edits
    ADD CONSTRAINT knowledge_version_edits_pkey PRIMARY KEY (id);

ALTER TABLE ONLY knowledge.knowledge_versions
    ADD CONSTRAINT knowledge_versions_id_knowledge_id_key UNIQUE (id, knowledge_id);

ALTER TABLE ONLY knowledge.knowledge_versions
    ADD CONSTRAINT knowledge_versions_knowledge_id_version_no_key UNIQUE (knowledge_id, version_no);

ALTER TABLE ONLY knowledge.knowledge_versions
    ADD CONSTRAINT knowledge_versions_pkey PRIMARY KEY (id);

ALTER TABLE knowledge.knowledge_versions
    ADD CONSTRAINT knowledge_versions_retire_note_chk CHECK (((retired_reason IS DISTINCT FROM 'RETIRED'::text) OR (COALESCE(length(btrim(retire_note)), 0) > 0))) NOT VALID;

ALTER TABLE knowledge.knowledge_versions
    ADD CONSTRAINT knowledge_versions_review_needs_submission_chk CHECK (((state <> ALL (ARRAY['REVIEW'::text, 'APPROVED'::text])) OR (current_submission_id IS NOT NULL))) NOT VALID;

ALTER TABLE ONLY knowledge.reviews
    ADD CONSTRAINT reviews_pkey PRIMARY KEY (id);

ALTER TABLE knowledge.reviews
    ADD CONSTRAINT reviews_reason_nonblank_chk CHECK (((decision = 'APPROVE'::text) OR (COALESCE(length(btrim(reason)), 0) > 0))) NOT VALID;

ALTER TABLE knowledge.reviews
    ADD CONSTRAINT reviews_submission_required_chk CHECK ((submission_id IS NOT NULL)) NOT VALID;

ALTER TABLE knowledge.reviews
    ADD CONSTRAINT reviews_targets_hash_chk CHECK (((decision <> 'APPROVE'::text) OR (distribution_targets_hash IS NOT NULL))) NOT VALID;

ALTER TABLE ONLY knowledge.sharing_reviews
    ADD CONSTRAINT sharing_reviews_pkey PRIMARY KEY (id);

ALTER TABLE ONLY knowledge.submissions
    ADD CONSTRAINT submissions_id_version_id_key UNIQUE (id, version_id);

ALTER TABLE ONLY knowledge.submissions
    ADD CONSTRAINT submissions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY knowledge.submissions
    ADD CONSTRAINT submissions_version_id_submission_no_key UNIQUE (version_id, submission_no);

ALTER TABLE ONLY ops.active_pipeline
    ADD CONSTRAINT active_pipeline_pkey PRIMARY KEY (organization_id);

ALTER TABLE ONLY ops.artifact_edges
    ADD CONSTRAINT artifact_edges_from_artifact_id_to_artifact_id_relation_typ_key UNIQUE NULLS NOT DISTINCT (from_artifact_id, to_artifact_id, relation_type, ingestion_run_id, pipeline_run_id);

ALTER TABLE ONLY ops.artifact_edges
    ADD CONSTRAINT artifact_edges_pkey PRIMARY KEY (id);

ALTER TABLE ONLY ops.artifact_relation_rules
    ADD CONSTRAINT artifact_relation_rules_pkey PRIMARY KEY (relation_type, from_kind, to_kind);

ALTER TABLE ONLY ops.artifacts
    ADD CONSTRAINT artifacts_id_kind_organization_id_key UNIQUE (id, kind, organization_id);

ALTER TABLE ONLY ops.artifacts
    ADD CONSTRAINT artifacts_pkey PRIMARY KEY (id);

ALTER TABLE ONLY ops.artifacts
    ADD CONSTRAINT artifacts_target_uq UNIQUE NULLS NOT DISTINCT (kind, document_version_id, issue_id, outcome_id, knowledge_version_id, index_revision_id, distribution_id, revision);

ALTER TABLE ONLY ops.feedback
    ADD CONSTRAINT feedback_pkey PRIMARY KEY (id);

ALTER TABLE ONLY ops.idempotency_keys
    ADD CONSTRAINT idempotency_keys_pkey PRIMARY KEY (actor_id, operation, idem_key);

ALTER TABLE ONLY ops.model_versions
    ADD CONSTRAINT model_versions_id_role_dim_uq UNIQUE (id, role, embedding_dim);

ALTER TABLE ONLY ops.model_versions
    ADD CONSTRAINT model_versions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY ops.model_versions
    ADD CONSTRAINT model_versions_role_name_checksum_key UNIQUE (role, name, checksum);

ALTER TABLE ONLY ops.outbox
    ADD CONSTRAINT outbox_aggregate_id_aggregate_revision_event_type_key UNIQUE (aggregate_id, aggregate_revision, event_type);

ALTER TABLE ONLY ops.outbox
    ADD CONSTRAINT outbox_pkey PRIMARY KEY (event_id);

ALTER TABLE ONLY ops.pipeline_activations
    ADD CONSTRAINT pipeline_activations_pkey PRIMARY KEY (id);

ALTER TABLE ONLY ops.pipeline_activations
    ADD CONSTRAINT pipeline_activations_pointer_uq UNIQUE (id, organization_id, pipeline_version_id);

ALTER TABLE ONLY ops.pipeline_runs
    ADD CONSTRAINT pipeline_runs_idempotency_key_key UNIQUE (idempotency_key);

ALTER TABLE ONLY ops.pipeline_runs
    ADD CONSTRAINT pipeline_runs_pkey PRIMARY KEY (id);

ALTER TABLE ONLY ops.pipeline_steps
    ADD CONSTRAINT pipeline_steps_pkey PRIMARY KEY (run_id, step, attempt);

ALTER TABLE ONLY ops.pipeline_versions
    ADD CONSTRAINT pipeline_versions_code_key UNIQUE (code);

ALTER TABLE ONLY ops.pipeline_versions
    ADD CONSTRAINT pipeline_versions_config_hash_key UNIQUE (config_hash);

ALTER TABLE ONLY ops.pipeline_versions
    ADD CONSTRAINT pipeline_versions_index_namespace_key UNIQUE (index_namespace);

ALTER TABLE ONLY ops.pipeline_versions
    ADD CONSTRAINT pipeline_versions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY ops.prompt_versions
    ADD CONSTRAINT prompt_versions_pkey PRIMARY KEY (id);

ALTER TABLE ONLY ops.prompt_versions
    ADD CONSTRAINT prompt_versions_prompt_key_version_key UNIQUE (prompt_key, version);

ALTER TABLE ONLY ops.rag_request_acls
    ADD CONSTRAINT rag_request_acls_pkey PRIMARY KEY (rag_request_id, acl_id);

ALTER TABLE ONLY ops.rag_request_sources
    ADD CONSTRAINT rag_request_sources_pkey PRIMARY KEY (request_id, stage, chunk_id);

ALTER TABLE ONLY ops.rag_requests
    ADD CONSTRAINT rag_requests_pkey PRIMARY KEY (id);

ALTER TABLE ONLY ops.scheduled_locks
    ADD CONSTRAINT scheduled_locks_pkey PRIMARY KEY (name);

CREATE INDEX audit_events_actor_idx ON ONLY audit.audit_events USING btree (actor_id, occurred_at);

CREATE INDEX audit_events_actor_person_idx ON ONLY audit.audit_events USING btree (actor_person_id, occurred_at);

CREATE INDEX audit_events_default_actor_id_occurred_at_idx ON audit.audit_events_default USING btree (actor_id, occurred_at);

CREATE INDEX audit_events_default_actor_person_id_occurred_at_idx ON audit.audit_events_default USING btree (actor_person_id, occurred_at);

CREATE INDEX audit_events_request_idx ON ONLY audit.audit_events USING btree (request_id);

CREATE INDEX audit_events_default_request_id_idx ON audit.audit_events_default USING btree (request_id);

CREATE INDEX audit_events_target_idx ON ONLY audit.audit_events USING btree (target_resource_id, occurred_at);

CREATE INDEX audit_events_default_target_resource_id_occurred_at_idx ON audit.audit_events_default USING btree (target_resource_id, occurred_at);

CREATE INDEX actions_department_task_idx ON casework.actions USING btree (department_task_id) WHERE (department_task_id IS NOT NULL);

CREATE INDEX ai_analyses_case_idx ON casework.ai_analyses USING btree (issue_id, created_at DESC);

CREATE INDEX case_department_task_transitions_task_idx ON casework.issue_department_task_transitions USING btree (task_id, changed_at);

CREATE INDEX case_department_tasks_case_idx ON casework.issue_department_tasks USING btree (issue_id, status);

CREATE INDEX case_department_tasks_department_idx ON casework.issue_department_tasks USING btree (department_id, status);

CREATE UNIQUE INDEX case_department_tasks_open_uq ON casework.issue_department_tasks USING btree (issue_id, department_id, task_type) WHERE (status <> ALL (ARRAY['COMPLETED'::text, 'CANCELLED'::text]));

CREATE INDEX case_references_case_idx ON casework.issue_references USING btree (issue_id, added_at);

CREATE INDEX case_references_document_idx ON casework.issue_references USING btree (document_version_id) WHERE (document_version_id IS NOT NULL);

CREATE INDEX case_references_knowledge_idx ON casework.issue_references USING btree (knowledge_version_id) WHERE (knowledge_version_id IS NOT NULL);

CREATE INDEX cases_handler_idx ON casework.issues USING btree (handler_id, state);

CREATE INDEX cases_knowledge_requested_idx ON casework.issues USING btree (department_id) WHERE knowledge_requested;

CREATE INDEX cases_type_product_idx ON casework.issues USING btree (type_final, product_code, created_at);

CREATE UNIQUE INDEX issue_links_active_uq ON casework.issue_links USING btree (from_issue_id, to_issue_id, link_type) WHERE (removed_at IS NULL);

CREATE UNIQUE INDEX issue_links_one_duplicate_uq ON casework.issue_links USING btree (from_issue_id) WHERE ((removed_at IS NULL) AND (link_type = 'DUPLICATE_OF'::text));

CREATE INDEX issue_links_to_idx ON casework.issue_links USING btree (to_issue_id) WHERE (removed_at IS NULL);

CREATE UNIQUE INDEX issues_channel_external_uq ON casework.issues USING btree (channel, external_id) WHERE (external_id IS NOT NULL);

CREATE INDEX issues_connector_idx ON casework.issues USING btree (connector_id) WHERE (connector_id IS NOT NULL);

CREATE INDEX issues_dedup_idx ON casework.issues USING btree (dedup_key);

CREATE INDEX issues_received_department_idx ON casework.issues USING btree (received_department_id, received_at DESC);

CREATE INDEX issues_triage_queue_idx ON casework.issues USING btree (state, received_at) WHERE (state = ANY (ARRAY['ANALYZED'::text, 'ANALYSIS_FAILED'::text, 'QUARANTINED'::text]));

CREATE UNIQUE INDEX knowledge_candidates_open_dedup_uq ON casework.knowledge_candidates USING btree (dedup_key) WHERE (status = 'OPEN'::text);

CREATE INDEX opinions_department_task_idx ON casework.opinions USING btree (department_task_id) WHERE (department_task_id IS NOT NULL);

CREATE INDEX distribution_deliveries_retry_idx ON distribution.distribution_deliveries USING btree (distribution_id) WHERE (state = ANY (ARRAY['PENDING'::text, 'FAILED'::text]));

CREATE INDEX distribution_state_transitions_idx ON distribution.distribution_state_transitions USING btree (distribution_id, at);

CREATE UNIQUE INDEX distribution_targets_active_uq ON distribution.distribution_targets USING btree (version_id, department_id) WHERE (active AND (NOT excluded));

CREATE UNIQUE INDEX distributions_auto_plan_uq ON distribution.distributions USING btree (version_id) WHERE ((trigger = 'AUTO_ON_READY'::text) AND (state <> 'CANCELLED'::text));

CREATE INDEX distributions_policy_change_idx ON distribution.distributions USING btree (policy_change_id) WHERE (policy_change_id IS NOT NULL);

CREATE INDEX distributions_supersedes_idx ON distribution.distributions USING btree (supersedes_distribution_id) WHERE (supersedes_distribution_id IS NOT NULL);

CREATE INDEX receipt_bases_assignment_idx ON distribution.receipt_bases USING btree (assignment_id);

CREATE INDEX receipts_inbox_idx ON distribution.receipts USING btree (user_id, delivered_at DESC);

CREATE INDEX eval_item_sources_feedback_idx ON eval.eval_item_sources USING btree (feedback_id);

CREATE INDEX eval_runs_gate_idx ON eval.eval_runs USING btree (pipeline_version_id) WHERE (verdict = 'PASS'::text);

CREATE UNIQUE INDEX eval_runs_mlflow_uq ON eval.eval_runs USING btree (mlflow_run_id) WHERE (mlflow_run_id IS NOT NULL);

CREATE INDEX aces_principal_action_idx ON iam.aces USING btree (principal_id, action);

CREATE INDEX assignment_scope_grants_assignment_idx ON iam.assignment_scope_grants USING btree (assignment_id);

CREATE INDEX assignments_department_idx ON iam.assignments USING btree (department_id);

CREATE INDEX assignments_employment_idx ON iam.assignments USING btree (employment_id);

CREATE UNIQUE INDEX department_successions_primary_uq ON iam.department_successions USING btree (event_id, from_department_id) WHERE is_primary;

CREATE INDEX department_successions_to_idx ON iam.department_successions USING btree (to_department_id);

CREATE UNIQUE INDEX departments_external_key_uq ON iam.departments USING btree (organization_id, external_key) WHERE (external_key IS NOT NULL);

CREATE UNIQUE INDEX emergency_one_pending_uq ON iam.emergency_access_grants USING btree (resource_id, requester_id) WHERE (state = 'REQUESTED'::text);

CREATE INDEX emergency_state_idx ON iam.emergency_access_grants USING btree (organization_id, state);

CREATE INDEX employments_person_idx ON iam.employments USING btree (person_id);

CREATE INDEX external_identities_account_idx ON iam.external_identities USING btree (account_id);

CREATE UNIQUE INDEX http_sessions_ix1 ON iam.http_sessions USING btree (session_id);

CREATE INDEX http_sessions_ix2 ON iam.http_sessions USING btree (expiry_time);

CREATE INDEX http_sessions_ix3 ON iam.http_sessions USING btree (principal_name);

CREATE UNIQUE INDEX no_reader_one_open_uq ON iam.no_reader_alerts USING btree (resource_id) WHERE (state = 'OPEN'::text);

CREATE UNIQUE INDEX org_change_events_open_uq ON iam.org_change_events USING btree (department_id, change_type) WHERE (status = ANY (ARRAY['DRAFT'::text, 'PREVIEWED'::text, 'APPROVED'::text]));

CREATE INDEX org_change_events_status_idx ON iam.org_change_events USING btree (organization_id, status, effective_at);

CREATE INDEX org_change_events_sync_run_idx ON iam.org_change_events USING btree (sync_run_id) WHERE (sync_run_id IS NOT NULL);

CREATE UNIQUE INDEX org_sync_runs_applied_uq ON iam.org_sync_runs USING btree (organization_id, source, source_revision) WHERE (state = 'APPLIED'::text);

CREATE INDEX policy_template_entries_template_idx ON iam.policy_template_entries USING btree (template_id);

CREATE UNIQUE INDEX policy_templates_active_uq ON iam.policy_templates USING btree (organization_id, department_id, resource_type, classification_level) NULLS NOT DISTINCT WHERE (status = 'ACTIVE'::text);

CREATE INDEX policy_templates_policy_change_idx ON iam.policy_templates USING btree (policy_change_id) WHERE (policy_change_id IS NOT NULL);

CREATE UNIQUE INDEX principals_dept_uq ON iam.principals USING btree (department_id) WHERE (kind = 'DEPARTMENT'::text);

CREATE UNIQUE INDEX principals_everyone_uq ON iam.principals USING btree (organization_id) WHERE (kind = 'EVERYONE'::text);

CREATE UNIQUE INDEX principals_group_uq ON iam.principals USING btree (group_id) WHERE (kind = 'GROUP'::text);

CREATE UNIQUE INDEX principals_person_uq ON iam.principals USING btree (organization_id, person_id) WHERE (kind = 'USER'::text);

CREATE UNIQUE INDEX principals_role_uq ON iam.principals USING btree (organization_id, role_id) WHERE (kind = 'ROLE'::text);

CREATE UNIQUE INDEX principals_service_account_uq ON iam.principals USING btree (service_account_id) WHERE (kind = 'SERVICE_ACCOUNT'::text);

CREATE UNIQUE INDEX principals_user_uq ON iam.principals USING btree (user_id) WHERE (kind = 'USER'::text);

CREATE INDEX resource_dependencies_src_idx ON iam.resource_dependencies USING btree (depends_on_resource_id);

CREATE INDEX resource_dependency_closure_source_idx ON iam.resource_dependency_closure USING btree (source_resource_id);

CREATE INDEX resource_policies_acl_idx ON iam.resource_policies USING btree (acl_id);

CREATE INDEX resource_policies_direct_acl_idx ON iam.resource_policies USING btree (direct_acl_id) WHERE (direct_acl_id IS NOT NULL);

CREATE INDEX resource_policies_owner_department_idx ON iam.resource_policies USING btree (owner_department_id);

CREATE INDEX resource_policies_parent_idx ON iam.resource_policies USING btree (parent_resource_id);

CREATE INDEX resource_policies_template_idx ON iam.resource_policies USING btree (template_id) WHERE (template_id IS NOT NULL);

CREATE INDEX resource_policy_paths_acl_idx ON iam.resource_policy_paths USING btree (ancestor_acl_id);

CREATE INDEX resource_policy_paths_ancestor_idx ON iam.resource_policy_paths USING btree (ancestor_resource_id);

CREATE INDEX scope_grants_principal_idx ON iam.scope_grants USING btree (principal_id);

CREATE INDEX session_contexts_account_idx ON iam.session_contexts USING btree (account_id);

CREATE UNIQUE INDEX users_login_uq ON iam.users USING btree (organization_id, lower(login));

CREATE INDEX users_person_idx ON iam.users USING btree (person_id);

CREATE INDEX ingestion_runs_connector_idx ON ingestion.ingestion_runs USING btree (connector_id, created_at DESC);

CREATE INDEX ingestion_steps_run_idx ON ingestion.ingestion_steps USING btree (run_id);

CREATE INDEX ingestion_steps_voice_idx ON ingestion.ingestion_steps USING btree (issue_id);

CREATE INDEX job_authorizations_job_idx ON ingestion.job_authorizations USING btree (job_id);

CREATE INDEX blobs_staged_idx ON intake.blobs USING btree (created_at) WHERE (state = 'STAGED'::text);

CREATE INDEX document_folders_archived_idx ON intake.document_folders USING btree (id) WHERE (archived_at IS NOT NULL);

CREATE INDEX document_folders_department_idx ON intake.document_folders USING btree (organization_id, owner_department_id) WHERE (archived_at IS NULL);

CREATE INDEX document_folders_parent_idx ON intake.document_folders USING btree (parent_id) WHERE (parent_id IS NOT NULL);

CREATE UNIQUE INDEX document_folders_sibling_name_uq ON intake.document_folders USING btree (owner_department_id, parent_id, lower(btrim(name))) NULLS NOT DISTINCT WHERE (archived_at IS NULL);

CREATE INDEX documents_disposed_idx ON intake.documents USING btree (id) WHERE (disposed_at IS NOT NULL);

CREATE INDEX documents_folder_idx ON intake.documents USING btree (folder_id) WHERE (folder_id IS NOT NULL);

CREATE INDEX documents_owner_active_idx ON intake.documents USING btree (owner_department_id) WHERE (disposed_at IS NULL);

CREATE UNIQUE INDEX approval_line_steps_dept_uq ON knowledge.approval_line_steps USING btree (line_id, step_kind, department_id);

CREATE UNIQUE INDEX approval_line_steps_final_uq ON knowledge.approval_line_steps USING btree (line_id) WHERE (step_kind = 'FINAL'::text);

CREATE INDEX approval_line_steps_inbox_idx ON knowledge.approval_line_steps USING btree (department_id, state);

CREATE INDEX approval_lines_case_idx ON knowledge.approval_lines USING btree (issue_id);

CREATE UNIQUE INDEX approval_lines_open_uq ON knowledge.approval_lines USING btree (version_id) WHERE (state = ANY (ARRAY['COMPOSED'::text, 'IN_PROGRESS'::text]));

CREATE INDEX chunk_embeddings_hnsw_1024_idx ON knowledge.chunk_embeddings USING hnsw (((embedding)::public.vector(1024)) public.vector_cosine_ops) WHERE (dims = 1024);

CREATE INDEX chunk_embeddings_model_idx ON knowledge.chunk_embeddings USING btree (embedding_model_version_id);

CREATE INDEX chunks_acl_idx ON knowledge.chunks USING btree (acl_id);

CREATE INDEX chunks_search_tsv_idx ON knowledge.chunks USING gin (search_tsv);

CREATE INDEX graph_extractions_resource ON knowledge.graph_extractions USING btree (organization_id, resource_id);

CREATE INDEX graph_mentions_entity ON knowledge.graph_mentions USING btree (entity_id, index_revision_id);

CREATE INDEX graph_relations_from ON knowledge.graph_relations USING btree (from_entity_id) WHERE (valid_to IS NULL);

CREATE INDEX graph_relations_to ON knowledge.graph_relations USING btree (to_entity_id) WHERE (valid_to IS NULL);

CREATE INDEX index_revisions_doc_ready_idx ON knowledge.index_revisions USING btree (document_version_id) WHERE (ready AND (superseded_at IS NULL) AND (source_kind = 'DOCUMENT_VERSION'::text));

CREATE INDEX index_revisions_ready_idx ON knowledge.index_revisions USING btree (version_id) WHERE (ready AND (superseded_at IS NULL));

CREATE INDEX knowledge_reuse_case_idx ON knowledge.knowledge_reuse USING btree (target_issue_id);

CREATE INDEX knowledge_reuse_version_idx ON knowledge.knowledge_reuse USING btree (knowledge_version_id);

CREATE UNIQUE INDEX knowledge_sources_version_case_uq ON knowledge.knowledge_sources USING btree (version_id, issue_id) WHERE (issue_id IS NOT NULL);

CREATE INDEX knowledge_sources_version_idx ON knowledge.knowledge_sources USING btree (version_id);

CREATE INDEX knowledge_version_edits_version_idx ON knowledge.knowledge_version_edits USING btree (version_id, edited_at);

CREATE UNIQUE INDEX knowledge_versions_one_open_uq ON knowledge.knowledge_versions USING btree (knowledge_id) WHERE (state = ANY (ARRAY['DRAFT'::text, 'REVIEW'::text]));

CREATE INDEX knowledge_versions_review_due_idx ON knowledge.knowledge_versions USING btree (review_due_at) WHERE ((state = 'PUBLISHED'::text) AND (review_due_at IS NOT NULL));

CREATE INDEX knowledge_versions_state_idx ON knowledge.knowledge_versions USING btree (state);

CREATE INDEX reviews_submission_idx ON knowledge.reviews USING btree (submission_id);

CREATE INDEX artifact_edges_from_idx ON ops.artifact_edges USING btree (from_artifact_id);

CREATE INDEX artifact_edges_job_idx ON ops.artifact_edges USING btree (job_id);

CREATE INDEX artifact_edges_to_idx ON ops.artifact_edges USING btree (to_artifact_id);

CREATE INDEX feedback_improvement_idx ON ops.feedback USING btree (knowledge_version_id, created_at) WHERE (rating = 'NEEDS_IMPROVEMENT'::text);

CREATE INDEX idempotency_keys_expiry_idx ON ops.idempotency_keys USING btree (expires_at);

CREATE INDEX outbox_claim_idx ON ops.outbox USING btree (available_at) WHERE (state = ANY (ARRAY['PENDING'::text, 'RETRY_WAIT'::text]));

CREATE INDEX outbox_lease_idx ON ops.outbox USING btree (lease_until) WHERE (state = 'RUNNING'::text);

CREATE INDEX pipeline_activations_org_idx ON ops.pipeline_activations USING btree (organization_id, created_at DESC);

CREATE INDEX pipeline_activations_version_idx ON ops.pipeline_activations USING btree (organization_id, pipeline_version_id, kind);

CREATE INDEX pipeline_runs_job_idx ON ops.pipeline_runs USING btree (job_id);

CREATE INDEX pipeline_runs_orchestrator_ref_idx ON ops.pipeline_runs USING btree (orchestrator, orchestrator_run_ref) WHERE (orchestrator_run_ref IS NOT NULL);

CREATE INDEX rag_request_acls_acl_idx ON ops.rag_request_acls USING btree (acl_id);

CREATE INDEX rag_requests_actor_idx ON ops.rag_requests USING btree (actor_id, created_at DESC);

CREATE INDEX rag_requests_org_created_idx ON ops.rag_requests USING btree (organization_id, created_at DESC);

ALTER INDEX audit.audit_events_actor_idx ATTACH PARTITION audit.audit_events_default_actor_id_occurred_at_idx;

ALTER INDEX audit.audit_events_actor_person_idx ATTACH PARTITION audit.audit_events_default_actor_person_id_occurred_at_idx;

ALTER INDEX audit.audit_events_pkey ATTACH PARTITION audit.audit_events_default_pkey;

ALTER INDEX audit.audit_events_request_idx ATTACH PARTITION audit.audit_events_default_request_id_idx;

ALTER INDEX audit.audit_events_target_idx ATTACH PARTITION audit.audit_events_default_target_resource_id_occurred_at_idx;

CREATE TRIGGER audit_events_append_only BEFORE DELETE OR UPDATE ON audit.audit_events FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER ai_analyses_append_only BEFORE DELETE OR UPDATE ON casework.ai_analyses FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER case_department_task_transitions_append_only BEFORE DELETE OR UPDATE ON casework.issue_department_task_transitions FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER case_references_append_only BEFORE DELETE OR UPDATE ON casework.issue_references FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER human_decisions_append_only BEFORE DELETE OR UPDATE ON casework.human_decisions FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER opinion_revisions_append_only BEFORE DELETE OR UPDATE ON casework.opinion_revisions FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER distribution_state_transitions_append_only BEFORE DELETE OR UPDATE ON distribution.distribution_state_transitions FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER receipt_bases_no_delete BEFORE DELETE ON distribution.receipt_bases FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER receipt_bases_revoke_only BEFORE UPDATE ON distribution.receipt_bases FOR EACH ROW EXECUTE FUNCTION iam.allow_only_revoke();

CREATE TRIGGER eval_item_sources_append_only BEFORE DELETE OR UPDATE ON eval.eval_item_sources FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER eval_runs_final_guard BEFORE DELETE OR UPDATE ON eval.eval_runs FOR EACH ROW EXECUTE FUNCTION eval.guard_eval_run_final();

CREATE TRIGGER aces_immutable BEFORE DELETE OR UPDATE ON iam.aces FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER acls_immutable BEFORE DELETE OR UPDATE ON iam.acls FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER org_change_approvals_append_only BEFORE DELETE OR UPDATE ON iam.org_change_approvals FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER permission_levels_immutable BEFORE DELETE OR UPDATE ON iam.permission_levels FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER policy_change_approvals_append_only BEFORE DELETE OR UPDATE ON iam.policy_change_approvals FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER ingestion_steps_no_delete BEFORE DELETE ON ingestion.ingestion_steps FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER job_authorization_actions_append_only BEFORE DELETE OR UPDATE ON ingestion.job_authorization_actions FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER job_authorizations_no_delete BEFORE DELETE ON ingestion.job_authorizations FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER job_authorizations_revoke_only BEFORE UPDATE ON ingestion.job_authorizations FOR EACH ROW EXECUTE FUNCTION iam.allow_only_revoke();

CREATE TRIGGER approval_step_decisions_append_only BEFORE DELETE OR UPDATE ON knowledge.approval_step_decisions FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER knowledge_version_edits_append_only BEFORE DELETE OR UPDATE ON knowledge.knowledge_version_edits FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER reviews_append_only BEFORE DELETE OR UPDATE ON knowledge.reviews FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER sharing_reviews_append_only BEFORE DELETE OR UPDATE ON knowledge.sharing_reviews FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER submissions_append_only BEFORE DELETE OR UPDATE ON knowledge.submissions FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER artifact_edges_append_only BEFORE DELETE OR UPDATE ON ops.artifact_edges FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER artifact_relation_rules_immutable BEFORE DELETE OR UPDATE ON ops.artifact_relation_rules FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER pipeline_activations_append_only BEFORE DELETE OR UPDATE ON ops.pipeline_activations FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER prompt_versions_immutable BEFORE DELETE OR UPDATE ON ops.prompt_versions FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

CREATE TRIGGER rag_request_acls_append_only BEFORE DELETE OR UPDATE ON ops.rag_request_acls FOR EACH ROW EXECUTE FUNCTION iam.reject_mutation();

ALTER TABLE ONLY casework.actions
    ADD CONSTRAINT actions_assignee_id_fkey FOREIGN KEY (assignee_id) REFERENCES iam.users(id);

ALTER TABLE ONLY casework.actions
    ADD CONSTRAINT actions_decision_id_case_id_fkey FOREIGN KEY (decision_id, issue_id) REFERENCES casework.human_decisions(id, issue_id);

ALTER TABLE ONLY casework.actions
    ADD CONSTRAINT actions_department_task_fk FOREIGN KEY (department_task_id, issue_id) REFERENCES casework.issue_department_tasks(id, issue_id);

ALTER TABLE ONLY casework.ai_analyses
    ADD CONSTRAINT ai_analyses_case_id_fkey FOREIGN KEY (issue_id) REFERENCES casework.issues(id);

ALTER TABLE ONLY casework.ai_analyses
    ADD CONSTRAINT ai_analyses_model_version_id_fkey FOREIGN KEY (model_version_id) REFERENCES ops.model_versions(id);

ALTER TABLE ONLY casework.ai_analyses
    ADD CONSTRAINT ai_analyses_pipeline_version_id_fkey FOREIGN KEY (pipeline_version_id) REFERENCES ops.pipeline_versions(id);

ALTER TABLE ONLY casework.issue_assignments
    ADD CONSTRAINT case_assignments_assigned_by_fkey FOREIGN KEY (assigned_by) REFERENCES iam.users(id);

ALTER TABLE ONLY casework.issue_assignments
    ADD CONSTRAINT case_assignments_case_id_fkey FOREIGN KEY (issue_id) REFERENCES casework.issues(id);

ALTER TABLE ONLY casework.issue_assignments
    ADD CONSTRAINT case_assignments_handler_id_fkey FOREIGN KEY (handler_id) REFERENCES iam.users(id);

ALTER TABLE ONLY casework.issue_department_task_transitions
    ADD CONSTRAINT case_department_task_transitions_actor_id_fkey FOREIGN KEY (actor_id) REFERENCES iam.users(id);

ALTER TABLE ONLY casework.issue_department_task_transitions
    ADD CONSTRAINT case_department_task_transitions_task_id_fkey FOREIGN KEY (task_id) REFERENCES casework.issue_department_tasks(id);

ALTER TABLE ONLY casework.issue_department_tasks
    ADD CONSTRAINT case_department_tasks_assignee_id_organization_id_fkey FOREIGN KEY (assignee_id, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY casework.issue_department_tasks
    ADD CONSTRAINT case_department_tasks_case_id_organization_id_fkey FOREIGN KEY (issue_id, organization_id) REFERENCES casework.issues(id, organization_id);

ALTER TABLE ONLY casework.issue_department_tasks
    ADD CONSTRAINT case_department_tasks_department_id_organization_id_fkey FOREIGN KEY (department_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY casework.issue_department_tasks
    ADD CONSTRAINT case_department_tasks_requested_by_department_id_organizat_fkey FOREIGN KEY (requested_by_department_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY casework.issue_department_tasks
    ADD CONSTRAINT case_department_tasks_requested_by_user_id_organization_id_fkey FOREIGN KEY (requested_by_user_id, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY casework.issue_references
    ADD CONSTRAINT case_references_added_by_fkey FOREIGN KEY (added_by) REFERENCES iam.users(id);

ALTER TABLE ONLY casework.issue_references
    ADD CONSTRAINT case_references_case_id_fkey FOREIGN KEY (issue_id) REFERENCES casework.issues(id);

ALTER TABLE ONLY casework.issue_references
    ADD CONSTRAINT case_references_department_task_id_case_id_fkey FOREIGN KEY (department_task_id, issue_id) REFERENCES casework.issue_department_tasks(id, issue_id);

ALTER TABLE ONLY casework.issue_references
    ADD CONSTRAINT case_references_document_version_id_fkey FOREIGN KEY (document_version_id) REFERENCES intake.document_versions(id);

ALTER TABLE ONLY casework.issue_references
    ADD CONSTRAINT case_references_knowledge_version_id_fkey FOREIGN KEY (knowledge_version_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY casework.issue_state_transitions
    ADD CONSTRAINT case_state_transitions_actor_id_fkey FOREIGN KEY (actor_id) REFERENCES iam.users(id);

ALTER TABLE ONLY casework.issue_state_transitions
    ADD CONSTRAINT case_state_transitions_case_id_fkey FOREIGN KEY (issue_id) REFERENCES casework.issues(id);

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT cases_current_decision_fk FOREIGN KEY (current_decision_id, id) REFERENCES casework.human_decisions(id, issue_id);

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT cases_department_id_fkey FOREIGN KEY (department_id) REFERENCES iam.departments(id);

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT cases_department_org_fk FOREIGN KEY (department_id, organization_id) REFERENCES iam.departments(id, organization_id) NOT VALID;

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT cases_handler_id_fkey FOREIGN KEY (handler_id) REFERENCES iam.users(id);

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT cases_knowledge_requested_by_fkey FOREIGN KEY (knowledge_requested_by) REFERENCES iam.users(id);

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT cases_resource_org_fk FOREIGN KEY (id, organization_id) REFERENCES iam.secured_resources(id, organization_id);

ALTER TABLE ONLY casework.decision_opinions
    ADD CONSTRAINT decision_opinions_actor_id_fkey FOREIGN KEY (actor_id) REFERENCES iam.users(id);

ALTER TABLE ONLY casework.decision_opinions
    ADD CONSTRAINT decision_opinions_decision_id_case_id_fkey FOREIGN KEY (decision_id, issue_id) REFERENCES casework.human_decisions(id, issue_id);

ALTER TABLE ONLY casework.decision_opinions
    ADD CONSTRAINT decision_opinions_opinion_id_case_id_fkey FOREIGN KEY (opinion_id, issue_id) REFERENCES casework.opinions(id, issue_id);

ALTER TABLE ONLY casework.decision_opinions
    ADD CONSTRAINT decision_opinions_opinion_id_opinion_revision_no_fkey FOREIGN KEY (opinion_id, opinion_revision_no) REFERENCES casework.opinion_revisions(opinion_id, revision_no);

ALTER TABLE ONLY casework.human_decisions
    ADD CONSTRAINT human_decisions_analysis_id_fkey FOREIGN KEY (analysis_id) REFERENCES casework.ai_analyses(id);

ALTER TABLE ONLY casework.human_decisions
    ADD CONSTRAINT human_decisions_case_id_fkey FOREIGN KEY (issue_id) REFERENCES casework.issues(id);

ALTER TABLE ONLY casework.human_decisions
    ADD CONSTRAINT human_decisions_decided_by_fkey FOREIGN KEY (decided_by) REFERENCES iam.users(id);

ALTER TABLE ONLY casework.human_decisions
    ADD CONSTRAINT human_decisions_supersedes_id_fkey FOREIGN KEY (supersedes_id) REFERENCES casework.human_decisions(id);

ALTER TABLE ONLY casework.issue_links
    ADD CONSTRAINT issue_links_created_by_organization_id_fkey FOREIGN KEY (created_by, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY casework.issue_links
    ADD CONSTRAINT issue_links_from_issue_id_organization_id_fkey FOREIGN KEY (from_issue_id, organization_id) REFERENCES casework.issues(id, organization_id);

ALTER TABLE ONLY casework.issue_links
    ADD CONSTRAINT issue_links_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY casework.issue_links
    ADD CONSTRAINT issue_links_removed_by_organization_id_fkey FOREIGN KEY (removed_by, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY casework.issue_links
    ADD CONSTRAINT issue_links_to_issue_id_organization_id_fkey FOREIGN KEY (to_issue_id, organization_id) REFERENCES casework.issues(id, organization_id);

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT issues_connector_fk FOREIGN KEY (connector_id, organization_id) REFERENCES ingestion.ingestion_connectors(id, organization_id);

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT issues_created_by_fkey FOREIGN KEY (created_by) REFERENCES iam.users(id);

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT issues_customer_id_fkey FOREIGN KEY (customer_id) REFERENCES iam.customers(id);

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT issues_dataset_id_fkey FOREIGN KEY (dataset_id) REFERENCES intake.source_datasets(id);

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT issues_id_resource_type_fkey FOREIGN KEY (id, resource_type) REFERENCES iam.secured_resources(id, resource_type);

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT issues_raw_blob_key_fkey FOREIGN KEY (raw_blob_key) REFERENCES intake.blobs(blob_key);

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT issues_received_department_fk FOREIGN KEY (received_department_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY casework.issues
    ADD CONSTRAINT issues_triaged_by_fkey FOREIGN KEY (triaged_by) REFERENCES iam.users(id);

ALTER TABLE ONLY casework.knowledge_candidate_issues
    ADD CONSTRAINT knowledge_candidate_cases_candidate_id_fkey FOREIGN KEY (candidate_id) REFERENCES casework.knowledge_candidates(id);

ALTER TABLE ONLY casework.knowledge_candidate_issues
    ADD CONSTRAINT knowledge_candidate_cases_case_id_fkey FOREIGN KEY (issue_id) REFERENCES casework.issues(id);

ALTER TABLE ONLY casework.knowledge_candidates
    ADD CONSTRAINT knowledge_candidates_department_id_fkey FOREIGN KEY (department_id) REFERENCES iam.departments(id);

ALTER TABLE ONLY casework.knowledge_candidates
    ADD CONSTRAINT knowledge_candidates_knowledge_version_id_fkey FOREIGN KEY (knowledge_version_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY casework.knowledge_candidates
    ADD CONSTRAINT knowledge_candidates_promoted_case_id_fkey FOREIGN KEY (promoted_issue_id) REFERENCES casework.issues(id);

ALTER TABLE ONLY casework.knowledge_candidates
    ADD CONSTRAINT knowledge_candidates_promoted_version_id_fkey FOREIGN KEY (promoted_version_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY casework.opinion_revisions
    ADD CONSTRAINT opinion_revisions_author_id_fkey FOREIGN KEY (author_id) REFERENCES iam.users(id);

ALTER TABLE ONLY casework.opinion_revisions
    ADD CONSTRAINT opinion_revisions_opinion_id_fkey FOREIGN KEY (opinion_id) REFERENCES casework.opinions(id);

ALTER TABLE ONLY casework.opinions
    ADD CONSTRAINT opinions_author_id_fkey FOREIGN KEY (author_id) REFERENCES iam.users(id);

ALTER TABLE ONLY casework.opinions
    ADD CONSTRAINT opinions_case_id_fkey FOREIGN KEY (issue_id) REFERENCES casework.issues(id);

ALTER TABLE ONLY casework.opinions
    ADD CONSTRAINT opinions_department_id_fkey FOREIGN KEY (department_id) REFERENCES iam.departments(id);

ALTER TABLE ONLY casework.opinions
    ADD CONSTRAINT opinions_department_task_fk FOREIGN KEY (department_task_id, issue_id, department_id) REFERENCES casework.issue_department_tasks(id, issue_id, department_id);

ALTER TABLE ONLY casework.outcome_evidence
    ADD CONSTRAINT outcome_evidence_document_version_id_fkey FOREIGN KEY (document_version_id) REFERENCES intake.document_versions(id);

ALTER TABLE ONLY casework.outcome_evidence
    ADD CONSTRAINT outcome_evidence_issue_fk FOREIGN KEY (issue_id) REFERENCES casework.issues(id);

ALTER TABLE ONLY casework.outcome_evidence
    ADD CONSTRAINT outcome_evidence_outcome_id_fkey FOREIGN KEY (outcome_id) REFERENCES casework.outcomes(id);

ALTER TABLE ONLY casework.outcome_evidence
    ADD CONSTRAINT outcome_evidence_recorded_by_fkey FOREIGN KEY (recorded_by) REFERENCES iam.users(id);

ALTER TABLE ONLY casework.outcomes
    ADD CONSTRAINT outcomes_decision_id_case_id_fkey FOREIGN KEY (decision_id, issue_id) REFERENCES casework.human_decisions(id, issue_id);

ALTER TABLE ONLY casework.outcomes
    ADD CONSTRAINT outcomes_verified_by_fkey FOREIGN KEY (verified_by) REFERENCES iam.users(id);

ALTER TABLE ONLY distribution.distribution_deliveries
    ADD CONSTRAINT distribution_deliveries_department_id_fkey FOREIGN KEY (department_id) REFERENCES iam.departments(id);

ALTER TABLE ONLY distribution.distribution_deliveries
    ADD CONSTRAINT distribution_deliveries_distribution_id_fkey FOREIGN KEY (distribution_id) REFERENCES distribution.distributions(id);

ALTER TABLE ONLY distribution.distribution_deliveries
    ADD CONSTRAINT distribution_deliveries_user_id_fkey FOREIGN KEY (user_id) REFERENCES iam.users(id);

ALTER TABLE ONLY distribution.distribution_resolution_departments
    ADD CONSTRAINT distribution_resolution_departments_department_id_fkey FOREIGN KEY (department_id) REFERENCES iam.departments(id);

ALTER TABLE ONLY distribution.distribution_resolution_departments
    ADD CONSTRAINT distribution_resolution_departments_distribution_id_fkey FOREIGN KEY (distribution_id) REFERENCES distribution.distribution_resolutions(distribution_id);

ALTER TABLE ONLY distribution.distribution_resolutions
    ADD CONSTRAINT distribution_resolutions_distribution_id_fkey FOREIGN KEY (distribution_id) REFERENCES distribution.distributions(id);

ALTER TABLE ONLY distribution.distribution_state_transitions
    ADD CONSTRAINT distribution_state_transitions_actor_id_fkey FOREIGN KEY (actor_id) REFERENCES iam.users(id);

ALTER TABLE ONLY distribution.distribution_state_transitions
    ADD CONSTRAINT distribution_state_transitions_distribution_id_fkey FOREIGN KEY (distribution_id) REFERENCES distribution.distributions(id);

ALTER TABLE ONLY distribution.distribution_targets
    ADD CONSTRAINT distribution_targets_department_id_fkey FOREIGN KEY (department_id) REFERENCES iam.departments(id);

ALTER TABLE ONLY distribution.distribution_targets
    ADD CONSTRAINT distribution_targets_distribution_id_fkey FOREIGN KEY (distribution_id) REFERENCES distribution.distributions(id);

ALTER TABLE ONLY distribution.distribution_targets
    ADD CONSTRAINT distribution_targets_version_fk FOREIGN KEY (distribution_id, version_id) REFERENCES distribution.distributions(id, version_id);

ALTER TABLE ONLY distribution.distributions
    ADD CONSTRAINT distributions_approved_by_fkey FOREIGN KEY (approved_by) REFERENCES iam.users(id);

ALTER TABLE ONLY distribution.distributions
    ADD CONSTRAINT distributions_created_by_fkey FOREIGN KEY (created_by) REFERENCES iam.users(id);

ALTER TABLE ONLY distribution.distributions
    ADD CONSTRAINT distributions_policy_change_id_fkey FOREIGN KEY (policy_change_id) REFERENCES iam.policy_change_requests(id);

ALTER TABLE ONLY distribution.distributions
    ADD CONSTRAINT distributions_supersedes_distribution_id_fkey FOREIGN KEY (supersedes_distribution_id) REFERENCES distribution.distributions(id);

ALTER TABLE ONLY distribution.distributions
    ADD CONSTRAINT distributions_version_id_fkey FOREIGN KEY (version_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY distribution.receipt_bases
    ADD CONSTRAINT receipt_bases_assignment_id_department_id_fkey FOREIGN KEY (assignment_id, department_id) REFERENCES iam.assignments(id, department_id);

ALTER TABLE ONLY distribution.receipt_bases
    ADD CONSTRAINT receipt_bases_distribution_id_user_id_fkey FOREIGN KEY (distribution_id, user_id) REFERENCES distribution.receipts(distribution_id, user_id);

ALTER TABLE ONLY distribution.receipts
    ADD CONSTRAINT receipts_department_id_fkey FOREIGN KEY (department_id) REFERENCES iam.departments(id);

ALTER TABLE ONLY distribution.receipts
    ADD CONSTRAINT receipts_distribution_id_fkey FOREIGN KEY (distribution_id) REFERENCES distribution.distributions(id);

ALTER TABLE ONLY distribution.receipts
    ADD CONSTRAINT receipts_user_id_fkey FOREIGN KEY (user_id) REFERENCES iam.users(id);

ALTER TABLE ONLY distribution.receipts
    ADD CONSTRAINT receipts_version_fk FOREIGN KEY (distribution_id, version_id) REFERENCES distribution.distributions(id, version_id);

ALTER TABLE ONLY eval.eval_item_sources
    ADD CONSTRAINT eval_item_sources_approved_by_fkey FOREIGN KEY (approved_by) REFERENCES iam.users(id);

ALTER TABLE ONLY eval.eval_item_sources
    ADD CONSTRAINT eval_item_sources_eval_item_id_fkey FOREIGN KEY (eval_item_id) REFERENCES eval.eval_items(id);

ALTER TABLE ONLY eval.eval_item_sources
    ADD CONSTRAINT eval_item_sources_feedback_id_fkey FOREIGN KEY (feedback_id) REFERENCES ops.feedback(id);

ALTER TABLE ONLY eval.eval_items
    ADD CONSTRAINT eval_items_access_subject_fkey FOREIGN KEY (access_subject) REFERENCES iam.users(id);

ALTER TABLE ONLY eval.eval_items
    ADD CONSTRAINT eval_items_eval_set_id_fkey FOREIGN KEY (eval_set_id) REFERENCES eval.eval_sets(id);

ALTER TABLE ONLY eval.eval_items
    ADD CONSTRAINT eval_items_reviewed_by_fkey FOREIGN KEY (reviewed_by) REFERENCES iam.users(id);

ALTER TABLE ONLY eval.eval_runs
    ADD CONSTRAINT eval_runs_eval_set_id_fkey FOREIGN KEY (eval_set_id) REFERENCES eval.eval_sets(id);

ALTER TABLE ONLY eval.eval_runs
    ADD CONSTRAINT eval_runs_pipeline_version_id_fkey FOREIGN KEY (pipeline_version_id) REFERENCES ops.pipeline_versions(id);

ALTER TABLE ONLY eval.eval_runs
    ADD CONSTRAINT eval_runs_started_by_fkey FOREIGN KEY (started_by) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.account_credentials
    ADD CONSTRAINT account_credentials_account_id_fkey FOREIGN KEY (account_id) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.aces
    ADD CONSTRAINT aces_acl_id_fkey FOREIGN KEY (acl_id) REFERENCES iam.acls(id);

ALTER TABLE ONLY iam.aces
    ADD CONSTRAINT aces_action_fkey FOREIGN KEY (action) REFERENCES iam.permissions(code);

ALTER TABLE ONLY iam.aces
    ADD CONSTRAINT aces_created_by_fkey FOREIGN KEY (created_by) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.aces
    ADD CONSTRAINT aces_emergency_grant_id_fkey FOREIGN KEY (emergency_grant_id) REFERENCES iam.emergency_access_grants(id);

ALTER TABLE ONLY iam.aces
    ADD CONSTRAINT aces_principal_id_fkey FOREIGN KEY (principal_id) REFERENCES iam.principals(id);

ALTER TABLE ONLY iam.acls
    ADD CONSTRAINT acls_created_by_fkey FOREIGN KEY (created_by) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.acls
    ADD CONSTRAINT acls_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.assignment_scope_grants
    ADD CONSTRAINT assignment_scope_grants_assignment_id_organization_id_fkey FOREIGN KEY (assignment_id, organization_id) REFERENCES iam.assignments(id, organization_id);

ALTER TABLE ONLY iam.assignment_scope_grants
    ADD CONSTRAINT assignment_scope_grants_customer_id_organization_id_fkey FOREIGN KEY (customer_id, organization_id) REFERENCES iam.customers(id, organization_id);

ALTER TABLE ONLY iam.assignment_scope_grants
    ADD CONSTRAINT assignment_scope_grants_department_id_organization_id_fkey FOREIGN KEY (department_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY iam.assignment_scope_grants
    ADD CONSTRAINT assignment_scope_grants_granted_by_fkey FOREIGN KEY (granted_by) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.assignment_scope_grants
    ADD CONSTRAINT assignment_scope_grants_policy_change_id_fkey FOREIGN KEY (policy_change_id) REFERENCES iam.policy_change_requests(id);

ALTER TABLE ONLY iam.assignment_scope_grants
    ADD CONSTRAINT assignment_scope_grants_project_id_organization_id_fkey FOREIGN KEY (project_id, organization_id) REFERENCES iam.projects(id, organization_id);

ALTER TABLE ONLY iam.assignments
    ADD CONSTRAINT assignments_department_id_organization_id_fkey FOREIGN KEY (department_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY iam.assignments
    ADD CONSTRAINT assignments_employment_id_organization_id_fkey FOREIGN KEY (employment_id, organization_id) REFERENCES iam.employments(id, organization_id);

ALTER TABLE ONLY iam.customers
    ADD CONSTRAINT customers_id_resource_type_fkey FOREIGN KEY (id, resource_type) REFERENCES iam.secured_resources(id, resource_type);

ALTER TABLE ONLY iam.customers
    ADD CONSTRAINT customers_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.department_successions
    ADD CONSTRAINT department_successions_created_by_organization_id_fkey FOREIGN KEY (created_by, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY iam.department_successions
    ADD CONSTRAINT department_successions_event_id_organization_id_fkey FOREIGN KEY (event_id, organization_id) REFERENCES iam.org_change_events(id, organization_id);

ALTER TABLE ONLY iam.department_successions
    ADD CONSTRAINT department_successions_from_department_id_organization_id_fkey FOREIGN KEY (from_department_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY iam.department_successions
    ADD CONSTRAINT department_successions_to_department_id_organization_id_fkey FOREIGN KEY (to_department_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY iam.departments
    ADD CONSTRAINT departments_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.departments
    ADD CONSTRAINT departments_parent_id_fkey FOREIGN KEY (parent_id) REFERENCES iam.departments(id);

ALTER TABLE ONLY iam.departments
    ADD CONSTRAINT departments_parent_same_org_fk FOREIGN KEY (parent_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY iam.emergency_access_grants
    ADD CONSTRAINT emergency_access_grants_decided_by_organization_id_fkey FOREIGN KEY (decided_by, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY iam.emergency_access_grants
    ADD CONSTRAINT emergency_access_grants_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.emergency_access_grants
    ADD CONSTRAINT emergency_access_grants_requester_id_organization_id_fkey FOREIGN KEY (requester_id, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY iam.emergency_access_grants
    ADD CONSTRAINT emergency_access_grants_resource_id_fkey FOREIGN KEY (resource_id) REFERENCES iam.secured_resources(id);

ALTER TABLE ONLY iam.emergency_access_grants
    ADD CONSTRAINT emergency_access_grants_revoked_by_organization_id_fkey FOREIGN KEY (revoked_by, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY iam.employments
    ADD CONSTRAINT employments_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.employments
    ADD CONSTRAINT employments_person_id_fkey FOREIGN KEY (person_id) REFERENCES iam.persons(id);

ALTER TABLE ONLY iam.external_identities
    ADD CONSTRAINT external_identities_account_id_fkey FOREIGN KEY (account_id) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.external_identities
    ADD CONSTRAINT external_identities_verified_by_fkey FOREIGN KEY (verified_by) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.group_memberships
    ADD CONSTRAINT group_memberships_assignment_id_organization_id_fkey FOREIGN KEY (assignment_id, organization_id) REFERENCES iam.assignments(id, organization_id);

ALTER TABLE ONLY iam.group_memberships
    ADD CONSTRAINT group_memberships_group_id_organization_id_fkey FOREIGN KEY (group_id, organization_id) REFERENCES iam.groups(id, organization_id);

ALTER TABLE ONLY iam.groups
    ADD CONSTRAINT groups_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.http_sessions_attributes
    ADD CONSTRAINT http_sessions_attributes_fk FOREIGN KEY (session_primary_id) REFERENCES iam.http_sessions(primary_id) ON DELETE CASCADE;

ALTER TABLE ONLY iam.login_attempts
    ADD CONSTRAINT login_attempts_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.memberships
    ADD CONSTRAINT memberships_principal_id_fkey FOREIGN KEY (principal_id) REFERENCES iam.principals(id);

ALTER TABLE ONLY iam.memberships
    ADD CONSTRAINT memberships_user_id_fkey FOREIGN KEY (user_id) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.no_reader_alerts
    ADD CONSTRAINT no_reader_alerts_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.no_reader_alerts
    ADD CONSTRAINT no_reader_alerts_resolved_by_organization_id_fkey FOREIGN KEY (resolved_by, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY iam.no_reader_alerts
    ADD CONSTRAINT no_reader_alerts_resource_id_fkey FOREIGN KEY (resource_id) REFERENCES iam.secured_resources(id);

ALTER TABLE ONLY iam.org_change_approvals
    ADD CONSTRAINT org_change_approvals_approver_id_organization_id_fkey FOREIGN KEY (approver_id, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY iam.org_change_approvals
    ADD CONSTRAINT org_change_approvals_event_id_organization_id_fkey FOREIGN KEY (event_id, organization_id) REFERENCES iam.org_change_events(id, organization_id);

ALTER TABLE ONLY iam.org_change_events
    ADD CONSTRAINT org_change_events_department_id_organization_id_fkey FOREIGN KEY (department_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY iam.org_change_events
    ADD CONSTRAINT org_change_events_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.org_change_events
    ADD CONSTRAINT org_change_events_requested_by_organization_id_fkey FOREIGN KEY (requested_by, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY iam.org_change_events
    ADD CONSTRAINT org_change_events_status_changed_by_organization_id_fkey FOREIGN KEY (status_changed_by, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY iam.org_change_events
    ADD CONSTRAINT org_change_events_sync_run_id_organization_id_fkey FOREIGN KEY (sync_run_id, organization_id) REFERENCES iam.org_sync_runs(id, organization_id);

ALTER TABLE ONLY iam.org_sync_runs
    ADD CONSTRAINT org_sync_runs_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.org_sync_runs
    ADD CONSTRAINT org_sync_runs_started_by_fkey FOREIGN KEY (started_by) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.org_sync_settings
    ADD CONSTRAINT org_sync_settings_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.org_sync_settings
    ADD CONSTRAINT org_sync_settings_updated_by_organization_id_fkey FOREIGN KEY (updated_by, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY iam.org_sync_staging
    ADD CONSTRAINT org_sync_staging_run_id_fkey FOREIGN KEY (run_id) REFERENCES iam.org_sync_runs(id);

ALTER TABLE ONLY iam.permission_levels
    ADD CONSTRAINT permission_levels_permission_code_fkey FOREIGN KEY (permission_code) REFERENCES iam.permissions(code);

ALTER TABLE ONLY iam.policy_change_approvals
    ADD CONSTRAINT policy_change_approvals_approver_id_fkey FOREIGN KEY (approver_id) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.policy_change_approvals
    ADD CONSTRAINT policy_change_approvals_request_id_fkey FOREIGN KEY (request_id) REFERENCES iam.policy_change_requests(id);

ALTER TABLE ONLY iam.policy_change_approvals
    ADD CONSTRAINT policy_change_approvals_source_resource_id_fkey FOREIGN KEY (source_resource_id) REFERENCES iam.secured_resources(id);

ALTER TABLE ONLY iam.policy_change_requests
    ADD CONSTRAINT policy_change_requests_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.policy_change_requests
    ADD CONSTRAINT policy_change_requests_requested_by_fkey FOREIGN KEY (requested_by) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.policy_change_requests
    ADD CONSTRAINT policy_change_requests_target_resource_id_fkey FOREIGN KEY (target_resource_id) REFERENCES iam.secured_resources(id);

ALTER TABLE ONLY iam.policy_change_requests
    ADD CONSTRAINT policy_change_requests_target_user_id_fkey FOREIGN KEY (target_user_id) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.policy_epoch
    ADD CONSTRAINT policy_epoch_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.policy_settings
    ADD CONSTRAINT policy_settings_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.policy_settings
    ADD CONSTRAINT policy_settings_updated_by_fkey FOREIGN KEY (updated_by) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.policy_template_entries
    ADD CONSTRAINT policy_template_entries_action_fkey FOREIGN KEY (action) REFERENCES iam.permissions(code);

ALTER TABLE ONLY iam.policy_template_entries
    ADD CONSTRAINT policy_template_entries_principal_id_fkey FOREIGN KEY (principal_id) REFERENCES iam.principals(id);

ALTER TABLE ONLY iam.policy_template_entries
    ADD CONSTRAINT policy_template_entries_template_id_fkey FOREIGN KEY (template_id) REFERENCES iam.policy_templates(id);

ALTER TABLE ONLY iam.policy_templates
    ADD CONSTRAINT policy_templates_created_by_organization_id_fkey FOREIGN KEY (created_by, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY iam.policy_templates
    ADD CONSTRAINT policy_templates_department_id_organization_id_fkey FOREIGN KEY (department_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY iam.policy_templates
    ADD CONSTRAINT policy_templates_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.policy_templates
    ADD CONSTRAINT policy_templates_policy_change_id_organization_id_fkey FOREIGN KEY (policy_change_id, organization_id) REFERENCES iam.policy_change_requests(id, organization_id);

ALTER TABLE ONLY iam.principals
    ADD CONSTRAINT principals_department_id_fkey FOREIGN KEY (department_id) REFERENCES iam.departments(id);

ALTER TABLE ONLY iam.principals
    ADD CONSTRAINT principals_group_id_fkey FOREIGN KEY (group_id) REFERENCES iam.groups(id);

ALTER TABLE ONLY iam.principals
    ADD CONSTRAINT principals_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.principals
    ADD CONSTRAINT principals_person_id_fkey FOREIGN KEY (person_id) REFERENCES iam.persons(id);

ALTER TABLE ONLY iam.principals
    ADD CONSTRAINT principals_role_id_fkey FOREIGN KEY (role_id) REFERENCES iam.roles(id);

ALTER TABLE ONLY iam.principals
    ADD CONSTRAINT principals_service_account_id_fkey FOREIGN KEY (service_account_id) REFERENCES iam.service_accounts(id);

ALTER TABLE ONLY iam.principals
    ADD CONSTRAINT principals_service_account_org_fk FOREIGN KEY (service_account_id, organization_id) REFERENCES iam.service_accounts(id, organization_id);

ALTER TABLE ONLY iam.principals
    ADD CONSTRAINT principals_user_id_fkey FOREIGN KEY (user_id) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.principals
    ADD CONSTRAINT principals_user_org_fk FOREIGN KEY (user_id, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY iam.principals
    ADD CONSTRAINT principals_user_person_fk FOREIGN KEY (user_id, person_id) REFERENCES iam.users(id, person_id) ON UPDATE CASCADE;

ALTER TABLE ONLY iam.projects
    ADD CONSTRAINT projects_customer_id_organization_id_fkey FOREIGN KEY (customer_id, organization_id) REFERENCES iam.customers(id, organization_id);

ALTER TABLE ONLY iam.projects
    ADD CONSTRAINT projects_id_resource_type_fkey FOREIGN KEY (id, resource_type) REFERENCES iam.secured_resources(id, resource_type);

ALTER TABLE ONLY iam.resource_dependencies
    ADD CONSTRAINT resource_dependencies_depends_on_resource_id_fkey FOREIGN KEY (depends_on_resource_id) REFERENCES iam.secured_resources(id);

ALTER TABLE ONLY iam.resource_dependencies
    ADD CONSTRAINT resource_dependencies_release_fk FOREIGN KEY (released_by_review_id) REFERENCES knowledge.sharing_reviews(id);

ALTER TABLE ONLY iam.resource_dependencies
    ADD CONSTRAINT resource_dependencies_required_action_fkey FOREIGN KEY (required_action) REFERENCES iam.permissions(code);

ALTER TABLE ONLY iam.resource_dependencies
    ADD CONSTRAINT resource_dependencies_resource_id_fkey FOREIGN KEY (resource_id) REFERENCES iam.secured_resources(id);

ALTER TABLE ONLY iam.resource_dependency_closure
    ADD CONSTRAINT resource_dependency_closure_resource_id_fkey FOREIGN KEY (resource_id) REFERENCES iam.secured_resources(id) ON DELETE CASCADE;

ALTER TABLE ONLY iam.resource_policies
    ADD CONSTRAINT resource_policies_acl_id_fkey FOREIGN KEY (acl_id) REFERENCES iam.acls(id);

ALTER TABLE ONLY iam.resource_policies
    ADD CONSTRAINT resource_policies_direct_acl_id_fkey FOREIGN KEY (direct_acl_id) REFERENCES iam.acls(id);

ALTER TABLE ONLY iam.resource_policies
    ADD CONSTRAINT resource_policies_owner_department_fk FOREIGN KEY (owner_department_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY iam.resource_policies
    ADD CONSTRAINT resource_policies_parent_resource_id_fkey FOREIGN KEY (parent_resource_id) REFERENCES iam.secured_resources(id);

ALTER TABLE ONLY iam.resource_policies
    ADD CONSTRAINT resource_policies_resource_id_fkey FOREIGN KEY (resource_id) REFERENCES iam.secured_resources(id);

ALTER TABLE ONLY iam.resource_policies
    ADD CONSTRAINT resource_policies_resource_org_fk FOREIGN KEY (resource_id, organization_id) REFERENCES iam.secured_resources(id, organization_id);

ALTER TABLE ONLY iam.resource_policies
    ADD CONSTRAINT resource_policies_template_fk FOREIGN KEY (template_id, organization_id, template_revision) REFERENCES iam.policy_templates(id, organization_id, revision);

ALTER TABLE ONLY iam.resource_policy_paths
    ADD CONSTRAINT resource_policy_paths_resource_id_fkey FOREIGN KEY (resource_id) REFERENCES iam.resource_policies(resource_id) ON DELETE CASCADE;

ALTER TABLE ONLY iam.resource_scope_values
    ADD CONSTRAINT resource_scope_values_customer_id_fkey FOREIGN KEY (customer_id) REFERENCES iam.customers(id);

ALTER TABLE ONLY iam.resource_scope_values
    ADD CONSTRAINT resource_scope_values_department_id_fkey FOREIGN KEY (department_id) REFERENCES iam.departments(id);

ALTER TABLE ONLY iam.resource_scope_values
    ADD CONSTRAINT resource_scope_values_project_id_fkey FOREIGN KEY (project_id) REFERENCES iam.projects(id);

ALTER TABLE ONLY iam.resource_scope_values
    ADD CONSTRAINT resource_scope_values_resource_id_fkey FOREIGN KEY (resource_id) REFERENCES iam.resource_policies(resource_id);

ALTER TABLE ONLY iam.role_bindings
    ADD CONSTRAINT role_bindings_assignment_id_fkey FOREIGN KEY (assignment_id) REFERENCES iam.assignments(id);

ALTER TABLE ONLY iam.role_bindings
    ADD CONSTRAINT role_bindings_granted_by_fkey FOREIGN KEY (granted_by) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.role_bindings
    ADD CONSTRAINT role_bindings_policy_change_id_fkey FOREIGN KEY (policy_change_id) REFERENCES iam.policy_change_requests(id);

ALTER TABLE ONLY iam.role_bindings
    ADD CONSTRAINT role_bindings_role_id_fkey FOREIGN KEY (role_id) REFERENCES iam.roles(id);

ALTER TABLE ONLY iam.role_permissions
    ADD CONSTRAINT role_permissions_permission_code_fkey FOREIGN KEY (permission_code) REFERENCES iam.permissions(code);

ALTER TABLE ONLY iam.role_permissions
    ADD CONSTRAINT role_permissions_role_id_fkey FOREIGN KEY (role_id) REFERENCES iam.roles(id);

ALTER TABLE ONLY iam.scope_grants
    ADD CONSTRAINT scope_grants_customer_id_fkey FOREIGN KEY (customer_id) REFERENCES iam.customers(id);

ALTER TABLE ONLY iam.scope_grants
    ADD CONSTRAINT scope_grants_department_id_fkey FOREIGN KEY (department_id) REFERENCES iam.departments(id);

ALTER TABLE ONLY iam.scope_grants
    ADD CONSTRAINT scope_grants_granted_by_fkey FOREIGN KEY (granted_by) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.scope_grants
    ADD CONSTRAINT scope_grants_principal_id_fkey FOREIGN KEY (principal_id) REFERENCES iam.principals(id);

ALTER TABLE ONLY iam.scope_grants
    ADD CONSTRAINT scope_grants_project_id_fkey FOREIGN KEY (project_id) REFERENCES iam.projects(id);

ALTER TABLE ONLY iam.secured_resources
    ADD CONSTRAINT secured_resources_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.secured_resources
    ADD CONSTRAINT secured_resources_owner_id_fkey FOREIGN KEY (owner_id) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.service_accounts
    ADD CONSTRAINT service_accounts_created_by_fkey FOREIGN KEY (created_by) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.service_accounts
    ADD CONSTRAINT service_accounts_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.service_accounts
    ADD CONSTRAINT service_accounts_owner_department_id_organization_id_fkey FOREIGN KEY (owner_department_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY iam.session_contexts
    ADD CONSTRAINT session_contexts_account_id_fkey FOREIGN KEY (account_id) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.session_contexts
    ADD CONSTRAINT session_contexts_assignment_id_employment_id_fkey FOREIGN KEY (assignment_id, employment_id) REFERENCES iam.assignments(id, employment_id);

ALTER TABLE ONLY iam.session_contexts
    ADD CONSTRAINT session_contexts_employment_id_fkey FOREIGN KEY (employment_id) REFERENCES iam.employments(id);

ALTER TABLE ONLY iam.session_contexts
    ADD CONSTRAINT session_contexts_session_id_fkey FOREIGN KEY (session_id) REFERENCES iam.http_sessions(primary_id) ON DELETE CASCADE;

ALTER TABLE ONLY iam.succession_items
    ADD CONSTRAINT succession_items_event_id_organization_id_fkey FOREIGN KEY (event_id, organization_id) REFERENCES iam.org_change_events(id, organization_id);

ALTER TABLE ONLY iam.succession_items
    ADD CONSTRAINT succession_items_resource_id_organization_id_fkey FOREIGN KEY (resource_id, organization_id) REFERENCES iam.secured_resources(id, organization_id);

ALTER TABLE ONLY iam.succession_items
    ADD CONSTRAINT succession_items_source_department_id_organization_id_fkey FOREIGN KEY (source_department_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY iam.succession_items
    ADD CONSTRAINT succession_items_successor_department_id_organization_id_fkey FOREIGN KEY (successor_department_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY iam.user_roles
    ADD CONSTRAINT user_roles_granted_by_fkey FOREIGN KEY (granted_by) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.user_roles
    ADD CONSTRAINT user_roles_role_id_fkey FOREIGN KEY (role_id) REFERENCES iam.roles(id);

ALTER TABLE ONLY iam.user_roles
    ADD CONSTRAINT user_roles_user_id_fkey FOREIGN KEY (user_id) REFERENCES iam.users(id);

ALTER TABLE ONLY iam.users
    ADD CONSTRAINT users_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY iam.users
    ADD CONSTRAINT users_person_id_fkey FOREIGN KEY (person_id) REFERENCES iam.persons(id);

ALTER TABLE ONLY ingestion.connector_scope_values
    ADD CONSTRAINT connector_scope_values_connector_id_organization_id_fkey FOREIGN KEY (connector_id, organization_id) REFERENCES ingestion.ingestion_connectors(id, organization_id);

ALTER TABLE ONLY ingestion.connector_scope_values
    ADD CONSTRAINT connector_scope_values_customer_id_organization_id_fkey FOREIGN KEY (customer_id, organization_id) REFERENCES iam.customers(id, organization_id);

ALTER TABLE ONLY ingestion.connector_scope_values
    ADD CONSTRAINT connector_scope_values_project_id_organization_id_fkey FOREIGN KEY (project_id, organization_id) REFERENCES iam.projects(id, organization_id);

ALTER TABLE ONLY ingestion.ingestion_connectors
    ADD CONSTRAINT ingestion_connectors_created_by_fkey FOREIGN KEY (created_by) REFERENCES iam.users(id);

ALTER TABLE ONLY ingestion.ingestion_connectors
    ADD CONSTRAINT ingestion_connectors_default_acl_id_fkey FOREIGN KEY (default_acl_id) REFERENCES iam.acls(id);

ALTER TABLE ONLY ingestion.ingestion_connectors
    ADD CONSTRAINT ingestion_connectors_id_resource_type_fkey FOREIGN KEY (id, resource_type) REFERENCES iam.secured_resources(id, resource_type);

ALTER TABLE ONLY ingestion.ingestion_connectors
    ADD CONSTRAINT ingestion_connectors_owner_department_id_organization_id_fkey FOREIGN KEY (owner_department_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY ingestion.ingestion_connectors
    ADD CONSTRAINT ingestion_connectors_service_account_id_organization_id_fkey FOREIGN KEY (service_account_id, organization_id) REFERENCES iam.service_accounts(id, organization_id);

ALTER TABLE ONLY ingestion.ingestion_runs
    ADD CONSTRAINT ingestion_runs_connector_id_organization_id_fkey FOREIGN KEY (connector_id, organization_id) REFERENCES ingestion.ingestion_connectors(id, organization_id);

ALTER TABLE ONLY ingestion.ingestion_runs
    ADD CONSTRAINT ingestion_runs_job_authorization_id_fkey FOREIGN KEY (job_authorization_id) REFERENCES ingestion.job_authorizations(id);

ALTER TABLE ONLY ingestion.ingestion_runs
    ADD CONSTRAINT ingestion_runs_job_authorization_id_job_id_service_account_fkey FOREIGN KEY (job_authorization_id, job_id, service_account_id) REFERENCES ingestion.job_authorizations(id, job_id, service_account_id);

ALTER TABLE ONLY ingestion.ingestion_runs
    ADD CONSTRAINT ingestion_runs_requested_by_fkey FOREIGN KEY (requested_by) REFERENCES iam.users(id);

ALTER TABLE ONLY ingestion.ingestion_runs
    ADD CONSTRAINT ingestion_runs_retry_of_run_id_fkey FOREIGN KEY (retry_of_run_id) REFERENCES ingestion.ingestion_runs(id);

ALTER TABLE ONLY ingestion.ingestion_runs
    ADD CONSTRAINT ingestion_runs_service_account_id_organization_id_fkey FOREIGN KEY (service_account_id, organization_id) REFERENCES iam.service_accounts(id, organization_id);

ALTER TABLE ONLY ingestion.ingestion_steps
    ADD CONSTRAINT ingestion_steps_executor_account_id_fkey FOREIGN KEY (executor_account_id) REFERENCES iam.users(id);

ALTER TABLE ONLY ingestion.ingestion_steps
    ADD CONSTRAINT ingestion_steps_executor_service_account_id_fkey FOREIGN KEY (executor_service_account_id) REFERENCES iam.service_accounts(id);

ALTER TABLE ONLY ingestion.ingestion_steps
    ADD CONSTRAINT ingestion_steps_issue_fk FOREIGN KEY (issue_id) REFERENCES casework.issues(id);

ALTER TABLE ONLY ingestion.ingestion_steps
    ADD CONSTRAINT ingestion_steps_pipeline_run_id_fkey FOREIGN KEY (pipeline_run_id) REFERENCES ops.pipeline_runs(id);

ALTER TABLE ONLY ingestion.ingestion_steps
    ADD CONSTRAINT ingestion_steps_retry_of_step_id_fkey FOREIGN KEY (retry_of_step_id) REFERENCES ingestion.ingestion_steps(id);

ALTER TABLE ONLY ingestion.ingestion_steps
    ADD CONSTRAINT ingestion_steps_run_id_fkey FOREIGN KEY (run_id) REFERENCES ingestion.ingestion_runs(id);

ALTER TABLE ONLY ingestion.job_authorization_actions
    ADD CONSTRAINT job_authorization_actions_action_fkey FOREIGN KEY (action) REFERENCES iam.permissions(code);

ALTER TABLE ONLY ingestion.job_authorization_actions
    ADD CONSTRAINT job_authorization_actions_authorization_id_fkey FOREIGN KEY (authorization_id) REFERENCES ingestion.job_authorizations(id);

ALTER TABLE ONLY ingestion.job_authorizations
    ADD CONSTRAINT job_authorizations_connector_id_organization_id_fkey FOREIGN KEY (connector_id, organization_id) REFERENCES ingestion.ingestion_connectors(id, organization_id);

ALTER TABLE ONLY ingestion.job_authorizations
    ADD CONSTRAINT job_authorizations_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY ingestion.job_authorizations
    ADD CONSTRAINT job_authorizations_requester_account_id_fkey FOREIGN KEY (requester_account_id) REFERENCES iam.users(id);

ALTER TABLE ONLY ingestion.job_authorizations
    ADD CONSTRAINT job_authorizations_requester_assignment_id_fkey FOREIGN KEY (requester_assignment_id) REFERENCES iam.assignments(id);

ALTER TABLE ONLY ingestion.job_authorizations
    ADD CONSTRAINT job_authorizations_requester_person_id_fkey FOREIGN KEY (requester_person_id) REFERENCES iam.persons(id);

ALTER TABLE ONLY ingestion.job_authorizations
    ADD CONSTRAINT job_authorizations_resource_id_fkey FOREIGN KEY (resource_id) REFERENCES iam.secured_resources(id);

ALTER TABLE ONLY ingestion.job_authorizations
    ADD CONSTRAINT job_authorizations_service_account_id_organization_id_fkey FOREIGN KEY (service_account_id, organization_id) REFERENCES iam.service_accounts(id, organization_id);

ALTER TABLE ONLY intake.blobs
    ADD CONSTRAINT blobs_created_by_fkey FOREIGN KEY (created_by) REFERENCES iam.users(id);

ALTER TABLE ONLY intake.data_provenance
    ADD CONSTRAINT data_provenance_case_id_fkey FOREIGN KEY (issue_id) REFERENCES casework.issues(id);

ALTER TABLE ONLY intake.data_provenance
    ADD CONSTRAINT data_provenance_dataset_id_fkey FOREIGN KEY (dataset_id) REFERENCES intake.source_datasets(id);

ALTER TABLE ONLY intake.data_provenance
    ADD CONSTRAINT data_provenance_document_version_id_fkey FOREIGN KEY (document_version_id) REFERENCES intake.document_versions(id);

ALTER TABLE ONLY intake.data_provenance
    ADD CONSTRAINT data_provenance_knowledge_version_id_fkey FOREIGN KEY (knowledge_version_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY intake.document_folders
    ADD CONSTRAINT document_folders_archived_by_organization_id_fkey FOREIGN KEY (archived_by, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY intake.document_folders
    ADD CONSTRAINT document_folders_created_by_organization_id_fkey FOREIGN KEY (created_by, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY intake.document_folders
    ADD CONSTRAINT document_folders_id_organization_id_fkey FOREIGN KEY (id, organization_id) REFERENCES iam.secured_resources(id, organization_id);

ALTER TABLE ONLY intake.document_folders
    ADD CONSTRAINT document_folders_id_resource_type_fkey FOREIGN KEY (id, resource_type) REFERENCES iam.secured_resources(id, resource_type);

ALTER TABLE ONLY intake.document_folders
    ADD CONSTRAINT document_folders_owner_department_id_organization_id_fkey FOREIGN KEY (owner_department_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY intake.document_folders
    ADD CONSTRAINT document_folders_parent_fk FOREIGN KEY (parent_id, owner_department_id, organization_id) REFERENCES intake.document_folders(id, owner_department_id, organization_id) DEFERRABLE;

ALTER TABLE ONLY intake.document_versions
    ADD CONSTRAINT document_versions_blob_key_fkey FOREIGN KEY (blob_key) REFERENCES intake.blobs(blob_key);

ALTER TABLE ONLY intake.document_versions
    ADD CONSTRAINT document_versions_created_by_fkey FOREIGN KEY (created_by) REFERENCES iam.users(id);

ALTER TABLE ONLY intake.document_versions
    ADD CONSTRAINT document_versions_dataset_id_fkey FOREIGN KEY (dataset_id) REFERENCES intake.source_datasets(id);

ALTER TABLE ONLY intake.document_versions
    ADD CONSTRAINT document_versions_document_id_fkey FOREIGN KEY (document_id) REFERENCES intake.documents(id);

ALTER TABLE ONLY intake.document_versions
    ADD CONSTRAINT document_versions_published_by_fkey FOREIGN KEY (published_by) REFERENCES iam.users(id);

ALTER TABLE ONLY intake.documents
    ADD CONSTRAINT documents_active_index_fk FOREIGN KEY (active_index_revision_id, published_version_id) REFERENCES knowledge.index_revisions(id, document_version_id) DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE ONLY intake.documents
    ADD CONSTRAINT documents_current_version_fk FOREIGN KEY (current_version_id, id) REFERENCES intake.document_versions(id, document_id) DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE ONLY intake.documents
    ADD CONSTRAINT documents_disposed_by_fkey FOREIGN KEY (disposed_by) REFERENCES iam.users(id);

ALTER TABLE ONLY intake.documents
    ADD CONSTRAINT documents_folder_fk FOREIGN KEY (folder_id, owner_department_id) REFERENCES intake.document_folders(id, owner_department_id) DEFERRABLE;

ALTER TABLE ONLY intake.documents
    ADD CONSTRAINT documents_id_resource_type_fkey FOREIGN KEY (id, resource_type) REFERENCES iam.secured_resources(id, resource_type);

ALTER TABLE ONLY intake.documents
    ADD CONSTRAINT documents_owner_department_id_fkey FOREIGN KEY (owner_department_id) REFERENCES iam.departments(id);

ALTER TABLE ONLY intake.documents
    ADD CONSTRAINT documents_published_version_fk FOREIGN KEY (published_version_id, id) REFERENCES intake.document_versions(id, document_id) DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE ONLY intake.source_datasets
    ADD CONSTRAINT source_datasets_reviewed_by_fkey FOREIGN KEY (reviewed_by) REFERENCES iam.users(id);

ALTER TABLE ONLY knowledge.approval_line_steps
    ADD CONSTRAINT approval_line_steps_decided_by_organization_id_fkey FOREIGN KEY (decided_by, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY knowledge.approval_line_steps
    ADD CONSTRAINT approval_line_steps_department_id_organization_id_fkey FOREIGN KEY (department_id, organization_id) REFERENCES iam.departments(id, organization_id);

ALTER TABLE ONLY knowledge.approval_line_steps
    ADD CONSTRAINT approval_line_steps_excluded_by_organization_id_fkey FOREIGN KEY (excluded_by, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY knowledge.approval_line_steps
    ADD CONSTRAINT approval_line_steps_line_id_organization_id_fkey FOREIGN KEY (line_id, organization_id) REFERENCES knowledge.approval_lines(id, organization_id);

ALTER TABLE ONLY knowledge.approval_line_steps
    ADD CONSTRAINT approval_line_steps_policy_change_id_fkey FOREIGN KEY (policy_change_id) REFERENCES iam.policy_change_requests(id);

ALTER TABLE ONLY knowledge.approval_line_steps
    ADD CONSTRAINT approval_line_steps_task_id_fkey FOREIGN KEY (task_id) REFERENCES casework.issue_department_tasks(id);

ALTER TABLE ONLY knowledge.approval_lines
    ADD CONSTRAINT approval_lines_case_id_organization_id_fkey FOREIGN KEY (issue_id, organization_id) REFERENCES casework.issues(id, organization_id);

ALTER TABLE ONLY knowledge.approval_lines
    ADD CONSTRAINT approval_lines_drafter_id_organization_id_fkey FOREIGN KEY (drafter_id, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY knowledge.approval_lines
    ADD CONSTRAINT approval_lines_submission_id_version_id_fkey FOREIGN KEY (submission_id, version_id) REFERENCES knowledge.submissions(id, version_id);

ALTER TABLE ONLY knowledge.approval_lines
    ADD CONSTRAINT approval_lines_version_id_fkey FOREIGN KEY (version_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY knowledge.approval_step_decisions
    ADD CONSTRAINT approval_step_decisions_decided_by_fkey FOREIGN KEY (decided_by) REFERENCES iam.users(id);

ALTER TABLE ONLY knowledge.approval_step_decisions
    ADD CONSTRAINT approval_step_decisions_review_id_fkey FOREIGN KEY (review_id) REFERENCES knowledge.reviews(id);

ALTER TABLE ONLY knowledge.approval_step_decisions
    ADD CONSTRAINT approval_step_decisions_step_id_line_id_fkey FOREIGN KEY (step_id, line_id) REFERENCES knowledge.approval_line_steps(id, line_id);

ALTER TABLE ONLY knowledge.issue_draft_origins
    ADD CONSTRAINT case_draft_origins_case_id_fkey FOREIGN KEY (issue_id) REFERENCES casework.issues(id);

ALTER TABLE ONLY knowledge.issue_draft_origins
    ADD CONSTRAINT case_draft_origins_version_id_fkey FOREIGN KEY (version_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY knowledge.chunk_embeddings
    ADD CONSTRAINT chunk_embeddings_chunk_id_fkey FOREIGN KEY (chunk_id) REFERENCES knowledge.chunks(id);

ALTER TABLE ONLY knowledge.chunk_embeddings
    ADD CONSTRAINT chunk_embeddings_embedding_model_version_id_fkey FOREIGN KEY (embedding_model_version_id) REFERENCES ops.model_versions(id);

ALTER TABLE ONLY knowledge.chunk_embeddings
    ADD CONSTRAINT chunk_embeddings_model_role_dims_fk FOREIGN KEY (embedding_model_version_id, model_role, dims) REFERENCES ops.model_versions(id, role, embedding_dim);

ALTER TABLE ONLY knowledge.chunks
    ADD CONSTRAINT chunks_acl_id_fkey FOREIGN KEY (acl_id) REFERENCES iam.acls(id);

ALTER TABLE ONLY knowledge.chunks
    ADD CONSTRAINT chunks_index_revision_id_fkey FOREIGN KEY (index_revision_id) REFERENCES knowledge.index_revisions(id);

ALTER TABLE ONLY knowledge.chunks
    ADD CONSTRAINT chunks_pipeline_run_id_fkey FOREIGN KEY (pipeline_run_id) REFERENCES ops.pipeline_runs(id);

ALTER TABLE ONLY knowledge.graph_entities
    ADD CONSTRAINT graph_entities_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY knowledge.graph_extractions
    ADD CONSTRAINT graph_extractions_index_revision_id_fkey FOREIGN KEY (index_revision_id) REFERENCES knowledge.index_revisions(id);

ALTER TABLE ONLY knowledge.graph_extractions
    ADD CONSTRAINT graph_extractions_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY knowledge.graph_mentions
    ADD CONSTRAINT graph_mentions_entity_id_fkey FOREIGN KEY (entity_id) REFERENCES knowledge.graph_entities(id);

ALTER TABLE ONLY knowledge.graph_mentions
    ADD CONSTRAINT graph_mentions_index_revision_id_fkey FOREIGN KEY (index_revision_id) REFERENCES knowledge.graph_extractions(index_revision_id);

ALTER TABLE ONLY knowledge.graph_relations
    ADD CONSTRAINT graph_relations_from_entity_id_fkey FOREIGN KEY (from_entity_id) REFERENCES knowledge.graph_entities(id);

ALTER TABLE ONLY knowledge.graph_relations
    ADD CONSTRAINT graph_relations_index_revision_id_fkey FOREIGN KEY (index_revision_id) REFERENCES knowledge.graph_extractions(index_revision_id);

ALTER TABLE ONLY knowledge.graph_relations
    ADD CONSTRAINT graph_relations_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY knowledge.graph_relations
    ADD CONSTRAINT graph_relations_to_entity_id_fkey FOREIGN KEY (to_entity_id) REFERENCES knowledge.graph_entities(id);

ALTER TABLE ONLY knowledge.index_revisions
    ADD CONSTRAINT index_revisions_document_version_fk FOREIGN KEY (document_version_id, document_id) REFERENCES intake.document_versions(id, document_id);

ALTER TABLE ONLY knowledge.index_revisions
    ADD CONSTRAINT index_revisions_pipeline_version_id_fkey FOREIGN KEY (pipeline_version_id) REFERENCES ops.pipeline_versions(id);

ALTER TABLE ONLY knowledge.index_revisions
    ADD CONSTRAINT index_revisions_version_id_fkey FOREIGN KEY (version_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY knowledge.knowledge
    ADD CONSTRAINT knowledge_active_index_fk FOREIGN KEY (active_index_revision_id, active_version_id) REFERENCES knowledge.index_revisions(id, version_id) DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE ONLY knowledge.knowledge
    ADD CONSTRAINT knowledge_active_version_fk FOREIGN KEY (active_version_id, id) REFERENCES knowledge.knowledge_versions(id, knowledge_id) DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE ONLY knowledge.knowledge
    ADD CONSTRAINT knowledge_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY knowledge.knowledge
    ADD CONSTRAINT knowledge_owner_id_fkey FOREIGN KEY (owner_id) REFERENCES iam.users(id);

ALTER TABLE ONLY knowledge.knowledge_reuse
    ADD CONSTRAINT knowledge_reuse_knowledge_version_id_fkey FOREIGN KEY (knowledge_version_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY knowledge.knowledge_reuse
    ADD CONSTRAINT knowledge_reuse_recorded_by_fkey FOREIGN KEY (recorded_by) REFERENCES iam.users(id);

ALTER TABLE ONLY knowledge.knowledge_reuse
    ADD CONSTRAINT knowledge_reuse_target_decision_id_target_case_id_fkey FOREIGN KEY (target_decision_id, target_issue_id) REFERENCES casework.human_decisions(id, issue_id);

ALTER TABLE ONLY knowledge.knowledge_sources
    ADD CONSTRAINT knowledge_sources_case_fk FOREIGN KEY (issue_id) REFERENCES casework.issues(id);

ALTER TABLE ONLY knowledge.knowledge_sources
    ADD CONSTRAINT knowledge_sources_document_version_id_fkey FOREIGN KEY (document_version_id) REFERENCES intake.document_versions(id);

ALTER TABLE ONLY knowledge.knowledge_sources
    ADD CONSTRAINT knowledge_sources_outcome_id_case_id_fkey FOREIGN KEY (outcome_id, issue_id) REFERENCES casework.outcomes(id, issue_id);

ALTER TABLE ONLY knowledge.knowledge_sources
    ADD CONSTRAINT knowledge_sources_version_id_fkey FOREIGN KEY (version_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY knowledge.knowledge_version_edits
    ADD CONSTRAINT knowledge_version_edits_editor_id_fkey FOREIGN KEY (editor_id) REFERENCES iam.users(id);

ALTER TABLE ONLY knowledge.knowledge_version_edits
    ADD CONSTRAINT knowledge_version_edits_version_id_fkey FOREIGN KEY (version_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY knowledge.knowledge_versions
    ADD CONSTRAINT knowledge_versions_ai_analysis_id_fkey FOREIGN KEY (ai_analysis_id) REFERENCES casework.ai_analyses(id);

ALTER TABLE ONLY knowledge.knowledge_versions
    ADD CONSTRAINT knowledge_versions_created_by_fkey FOREIGN KEY (created_by) REFERENCES iam.users(id);

ALTER TABLE ONLY knowledge.knowledge_versions
    ADD CONSTRAINT knowledge_versions_current_submission_fk FOREIGN KEY (current_submission_id, id) REFERENCES knowledge.submissions(id, version_id);

ALTER TABLE ONLY knowledge.knowledge_versions
    ADD CONSTRAINT knowledge_versions_id_resource_type_fkey FOREIGN KEY (id, resource_type) REFERENCES iam.secured_resources(id, resource_type);

ALTER TABLE ONLY knowledge.knowledge_versions
    ADD CONSTRAINT knowledge_versions_knowledge_id_fkey FOREIGN KEY (knowledge_id) REFERENCES knowledge.knowledge(id);

ALTER TABLE ONLY knowledge.knowledge_versions
    ADD CONSTRAINT knowledge_versions_revised_from_id_fkey FOREIGN KEY (revised_from_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY knowledge.knowledge_versions
    ADD CONSTRAINT knowledge_versions_submitted_by_fkey FOREIGN KEY (submitted_by) REFERENCES iam.users(id);

ALTER TABLE ONLY knowledge.reviews
    ADD CONSTRAINT reviews_reviewer_id_fkey FOREIGN KEY (reviewer_id) REFERENCES iam.users(id);

ALTER TABLE ONLY knowledge.reviews
    ADD CONSTRAINT reviews_submission_fk FOREIGN KEY (submission_id, version_id) REFERENCES knowledge.submissions(id, version_id);

ALTER TABLE ONLY knowledge.reviews
    ADD CONSTRAINT reviews_version_id_fkey FOREIGN KEY (version_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY knowledge.sharing_reviews
    ADD CONSTRAINT sharing_reviews_new_acl_id_fkey FOREIGN KEY (new_acl_id) REFERENCES iam.acls(id);

ALTER TABLE ONLY knowledge.sharing_reviews
    ADD CONSTRAINT sharing_reviews_policy_change_id_fkey FOREIGN KEY (policy_change_id) REFERENCES iam.policy_change_requests(id);

ALTER TABLE ONLY knowledge.sharing_reviews
    ADD CONSTRAINT sharing_reviews_reviewer_id_fkey FOREIGN KEY (reviewer_id) REFERENCES iam.users(id);

ALTER TABLE ONLY knowledge.sharing_reviews
    ADD CONSTRAINT sharing_reviews_version_id_fkey FOREIGN KEY (version_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY knowledge.submissions
    ADD CONSTRAINT submissions_submitted_by_fkey FOREIGN KEY (submitted_by) REFERENCES iam.users(id);

ALTER TABLE ONLY knowledge.submissions
    ADD CONSTRAINT submissions_version_id_fkey FOREIGN KEY (version_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY ops.active_pipeline
    ADD CONSTRAINT active_pipeline_activation_fk FOREIGN KEY (activation_id, organization_id, pipeline_version_id) REFERENCES ops.pipeline_activations(id, organization_id, pipeline_version_id);

ALTER TABLE ONLY ops.active_pipeline
    ADD CONSTRAINT active_pipeline_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY ops.active_pipeline
    ADD CONSTRAINT active_pipeline_pipeline_version_id_fkey FOREIGN KEY (pipeline_version_id) REFERENCES ops.pipeline_versions(id);

ALTER TABLE ONLY ops.active_pipeline
    ADD CONSTRAINT active_pipeline_switched_by_fkey FOREIGN KEY (switched_by) REFERENCES iam.users(id);

ALTER TABLE ONLY ops.artifact_edges
    ADD CONSTRAINT artifact_edges_from_artifact_id_from_kind_organization_id_fkey FOREIGN KEY (from_artifact_id, from_kind, organization_id) REFERENCES ops.artifacts(id, kind, organization_id);

ALTER TABLE ONLY ops.artifact_edges
    ADD CONSTRAINT artifact_edges_ingestion_run_id_fkey FOREIGN KEY (ingestion_run_id) REFERENCES ingestion.ingestion_runs(id);

ALTER TABLE ONLY ops.artifact_edges
    ADD CONSTRAINT artifact_edges_pipeline_run_id_fkey FOREIGN KEY (pipeline_run_id) REFERENCES ops.pipeline_runs(id);

ALTER TABLE ONLY ops.artifact_edges
    ADD CONSTRAINT artifact_edges_relation_type_from_kind_to_kind_fkey FOREIGN KEY (relation_type, from_kind, to_kind) REFERENCES ops.artifact_relation_rules(relation_type, from_kind, to_kind);

ALTER TABLE ONLY ops.artifact_edges
    ADD CONSTRAINT artifact_edges_to_artifact_id_to_kind_organization_id_fkey FOREIGN KEY (to_artifact_id, to_kind, organization_id) REFERENCES ops.artifacts(id, kind, organization_id);

ALTER TABLE ONLY ops.artifacts
    ADD CONSTRAINT artifacts_case_id_fkey FOREIGN KEY (issue_id) REFERENCES casework.issues(id);

ALTER TABLE ONLY ops.artifacts
    ADD CONSTRAINT artifacts_distribution_id_fkey FOREIGN KEY (distribution_id) REFERENCES distribution.distributions(id);

ALTER TABLE ONLY ops.artifacts
    ADD CONSTRAINT artifacts_document_version_id_fkey FOREIGN KEY (document_version_id) REFERENCES intake.document_versions(id);

ALTER TABLE ONLY ops.artifacts
    ADD CONSTRAINT artifacts_index_revision_id_fkey FOREIGN KEY (index_revision_id) REFERENCES knowledge.index_revisions(id);

ALTER TABLE ONLY ops.artifacts
    ADD CONSTRAINT artifacts_knowledge_version_id_fkey FOREIGN KEY (knowledge_version_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY ops.artifacts
    ADD CONSTRAINT artifacts_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY ops.artifacts
    ADD CONSTRAINT artifacts_outcome_id_fkey FOREIGN KEY (outcome_id) REFERENCES casework.outcomes(id);

ALTER TABLE ONLY ops.feedback
    ADD CONSTRAINT feedback_author_id_fkey FOREIGN KEY (author_id) REFERENCES iam.users(id);

ALTER TABLE ONLY ops.feedback
    ADD CONSTRAINT feedback_case_id_fkey FOREIGN KEY (issue_id) REFERENCES casework.issues(id);

ALTER TABLE ONLY ops.feedback
    ADD CONSTRAINT feedback_knowledge_version_id_fkey FOREIGN KEY (knowledge_version_id) REFERENCES knowledge.knowledge_versions(id);

ALTER TABLE ONLY ops.feedback
    ADD CONSTRAINT feedback_rag_request_id_fkey FOREIGN KEY (rag_request_id) REFERENCES ops.rag_requests(id);

ALTER TABLE ONLY ops.idempotency_keys
    ADD CONSTRAINT idempotency_keys_actor_id_fkey FOREIGN KEY (actor_id) REFERENCES iam.users(id);

ALTER TABLE ONLY ops.model_versions
    ADD CONSTRAINT model_versions_approved_by_fkey FOREIGN KEY (approved_by) REFERENCES iam.users(id);

ALTER TABLE ONLY ops.pipeline_activations
    ADD CONSTRAINT pipeline_activations_actor_account_id_fkey FOREIGN KEY (actor_account_id) REFERENCES iam.users(id);

ALTER TABLE ONLY ops.pipeline_activations
    ADD CONSTRAINT pipeline_activations_actor_org_fk FOREIGN KEY (actor_account_id, organization_id) REFERENCES iam.users(id, organization_id);

ALTER TABLE ONLY ops.pipeline_activations
    ADD CONSTRAINT pipeline_activations_gate_eval_run_id_fkey FOREIGN KEY (gate_eval_run_id) REFERENCES eval.eval_runs(id);

ALTER TABLE ONLY ops.pipeline_activations
    ADD CONSTRAINT pipeline_activations_gate_pass_fk FOREIGN KEY (gate_eval_run_id, pipeline_version_id, gate_verdict) REFERENCES eval.eval_runs(id, pipeline_version_id, verdict);

ALTER TABLE ONLY ops.pipeline_activations
    ADD CONSTRAINT pipeline_activations_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY ops.pipeline_activations
    ADD CONSTRAINT pipeline_activations_pipeline_version_id_fkey FOREIGN KEY (pipeline_version_id) REFERENCES ops.pipeline_versions(id);

ALTER TABLE ONLY ops.pipeline_activations
    ADD CONSTRAINT pipeline_activations_previous_pipeline_version_id_fkey FOREIGN KEY (previous_pipeline_version_id) REFERENCES ops.pipeline_versions(id);

ALTER TABLE ONLY ops.pipeline_runs
    ADD CONSTRAINT pipeline_runs_outbox_event_id_fkey FOREIGN KEY (outbox_event_id) REFERENCES ops.outbox(event_id);

ALTER TABLE ONLY ops.pipeline_runs
    ADD CONSTRAINT pipeline_runs_pipeline_version_id_fkey FOREIGN KEY (pipeline_version_id) REFERENCES ops.pipeline_versions(id);

ALTER TABLE ONLY ops.pipeline_steps
    ADD CONSTRAINT pipeline_steps_run_id_fkey FOREIGN KEY (run_id) REFERENCES ops.pipeline_runs(id);

ALTER TABLE ONLY ops.pipeline_versions
    ADD CONSTRAINT pipeline_versions_embedding_model_id_fkey FOREIGN KEY (embedding_model_id) REFERENCES ops.model_versions(id);

ALTER TABLE ONLY ops.pipeline_versions
    ADD CONSTRAINT pipeline_versions_generation_model_id_fkey FOREIGN KEY (generation_model_id) REFERENCES ops.model_versions(id);

ALTER TABLE ONLY ops.pipeline_versions
    ADD CONSTRAINT pipeline_versions_prompt_version_id_fkey FOREIGN KEY (prompt_version_id) REFERENCES ops.prompt_versions(id);

ALTER TABLE ONLY ops.pipeline_versions
    ADD CONSTRAINT pipeline_versions_reranker_model_id_fkey FOREIGN KEY (reranker_model_id) REFERENCES ops.model_versions(id);

ALTER TABLE ONLY ops.prompt_versions
    ADD CONSTRAINT prompt_versions_created_by_fkey FOREIGN KEY (created_by) REFERENCES iam.users(id);

ALTER TABLE ONLY ops.rag_request_acls
    ADD CONSTRAINT rag_request_acls_acl_id_fkey FOREIGN KEY (acl_id) REFERENCES iam.acls(id);

ALTER TABLE ONLY ops.rag_request_acls
    ADD CONSTRAINT rag_request_acls_rag_request_id_fkey FOREIGN KEY (rag_request_id) REFERENCES ops.rag_requests(id);

ALTER TABLE ONLY ops.rag_request_sources
    ADD CONSTRAINT rag_request_sources_chunk_id_fkey FOREIGN KEY (chunk_id) REFERENCES knowledge.chunks(id);

ALTER TABLE ONLY ops.rag_request_sources
    ADD CONSTRAINT rag_request_sources_index_revision_id_fkey FOREIGN KEY (index_revision_id) REFERENCES knowledge.index_revisions(id);

ALTER TABLE ONLY ops.rag_request_sources
    ADD CONSTRAINT rag_request_sources_request_id_fkey FOREIGN KEY (request_id) REFERENCES ops.rag_requests(id);

ALTER TABLE ONLY ops.rag_requests
    ADD CONSTRAINT rag_requests_actor_id_fkey FOREIGN KEY (actor_id) REFERENCES iam.users(id);

ALTER TABLE ONLY ops.rag_requests
    ADD CONSTRAINT rag_requests_case_id_fkey FOREIGN KEY (issue_id) REFERENCES casework.issues(id);

ALTER TABLE ONLY ops.rag_requests
    ADD CONSTRAINT rag_requests_model_version_id_fkey FOREIGN KEY (model_version_id) REFERENCES ops.model_versions(id);

ALTER TABLE ONLY ops.rag_requests
    ADD CONSTRAINT rag_requests_organization_id_fkey FOREIGN KEY (organization_id) REFERENCES iam.organizations(id);

ALTER TABLE ONLY ops.rag_requests
    ADD CONSTRAINT rag_requests_pipeline_version_id_fkey FOREIGN KEY (pipeline_version_id) REFERENCES ops.pipeline_versions(id);

ALTER TABLE ONLY ops.rag_requests
    ADD CONSTRAINT rag_requests_prompt_version_id_fkey FOREIGN KEY (prompt_version_id) REFERENCES ops.prompt_versions(id);

GRANT USAGE ON SCHEMA audit TO ekl_app;
GRANT USAGE ON SCHEMA audit TO ekl_audit_reader;

GRANT USAGE ON SCHEMA casework TO ekl_app;

GRANT USAGE ON SCHEMA distribution TO ekl_app;

GRANT USAGE ON SCHEMA eval TO ekl_app;

GRANT USAGE ON SCHEMA iam TO ekl_app;

GRANT USAGE ON SCHEMA ingestion TO ekl_app;

GRANT USAGE ON SCHEMA intake TO ekl_app;

GRANT USAGE ON SCHEMA knowledge TO ekl_app;

GRANT USAGE ON SCHEMA ops TO ekl_app;

GRANT ALL ON SCHEMA public TO ekl_owner;

GRANT SELECT,INSERT ON TABLE audit.audit_events TO ekl_app;
GRANT SELECT ON TABLE audit.audit_events TO ekl_audit_reader;

GRANT SELECT,INSERT ON TABLE audit.audit_events_default TO ekl_app;
GRANT SELECT ON TABLE audit.audit_events_default TO ekl_audit_reader;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE casework.actions TO ekl_app;

GRANT SELECT,INSERT ON TABLE casework.ai_analyses TO ekl_app;

GRANT SELECT,INSERT ON TABLE casework.issue_assignments TO ekl_app;

GRANT USAGE ON SEQUENCE casework.case_assignments_id_seq TO ekl_app;

GRANT SELECT,INSERT ON TABLE casework.issue_state_transitions TO ekl_app;

GRANT USAGE ON SEQUENCE casework.case_state_transitions_id_seq TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE casework.decision_opinions TO ekl_app;

GRANT SELECT,INSERT ON TABLE casework.human_decisions TO ekl_app;

GRANT SELECT,INSERT ON TABLE casework.issue_department_task_transitions TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE casework.issue_department_tasks TO ekl_app;

GRANT SELECT ON TABLE casework.issue_id_map TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE casework.issue_links TO ekl_app;

GRANT SELECT,INSERT ON TABLE casework.issue_references TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE casework.issues TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE casework.knowledge_candidate_issues TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE casework.knowledge_candidates TO ekl_app;

GRANT SELECT,INSERT ON TABLE casework.opinion_revisions TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE casework.opinions TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE casework.outcome_evidence TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE casework.outcomes TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE distribution.distribution_deliveries TO ekl_app;

GRANT SELECT,INSERT ON TABLE distribution.distribution_resolution_departments TO ekl_app;

GRANT SELECT,INSERT ON TABLE distribution.distribution_resolutions TO ekl_app;

GRANT SELECT,INSERT ON TABLE distribution.distribution_state_transitions TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE distribution.distribution_targets TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE distribution.distributions TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE distribution.receipt_bases TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE distribution.receipts TO ekl_app;

GRANT SELECT,INSERT ON TABLE eval.eval_item_sources TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE eval.eval_items TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE eval.eval_runs TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE eval.eval_sets TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.account_credentials TO ekl_app;

GRANT SELECT,INSERT ON TABLE iam.aces TO ekl_app;

GRANT SELECT,INSERT ON TABLE iam.acls TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.assignment_scope_grants TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.assignments TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.customers TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.department_successions TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.departments TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE iam.emergency_access_grants TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.employments TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.external_identities TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.group_memberships TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.groups TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.http_sessions TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.http_sessions_attributes TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.login_attempts TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.memberships TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE iam.no_reader_alerts TO ekl_app;

GRANT SELECT,INSERT ON TABLE iam.org_change_approvals TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE iam.org_change_events TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.org_sync_runs TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE iam.org_sync_settings TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.org_sync_staging TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.organizations TO ekl_app;

GRANT SELECT ON TABLE iam.permission_levels TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.permissions TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.persons TO ekl_app;

GRANT SELECT,INSERT ON TABLE iam.policy_change_approvals TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.policy_change_requests TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.policy_epoch TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE iam.policy_settings TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.policy_template_entries TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE iam.policy_templates TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.principals TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.projects TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.resource_dependencies TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.resource_dependency_closure TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.resource_policies TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.resource_policy_paths TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.resource_scope_values TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.role_bindings TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.role_permissions TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.roles TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.scope_grants TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.secured_resources TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.service_accounts TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.session_contexts TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE iam.succession_items TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.users TO ekl_app;

GRANT SELECT,UPDATE ON TABLE iam.user_accounts TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE iam.user_roles TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE ingestion.connector_scope_values TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE ingestion.ingestion_connectors TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE ingestion.ingestion_runs TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE ingestion.ingestion_steps TO ekl_app;

GRANT SELECT,INSERT ON TABLE ingestion.job_authorization_actions TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE ingestion.job_authorizations TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE intake.blobs TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE intake.data_provenance TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE intake.document_folders TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE intake.document_versions TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE intake.documents TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE intake.source_datasets TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE knowledge.approval_line_steps TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE knowledge.approval_lines TO ekl_app;

GRANT SELECT,INSERT ON TABLE knowledge.approval_step_decisions TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE knowledge.chunk_embeddings TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE knowledge.chunks TO ekl_app;

GRANT SELECT,INSERT ON TABLE knowledge.graph_entities TO ekl_app;

GRANT SELECT,INSERT ON TABLE knowledge.graph_extractions TO ekl_app;

GRANT SELECT,INSERT ON TABLE knowledge.graph_mentions TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE knowledge.graph_relations TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE knowledge.index_revisions TO ekl_app;

GRANT SELECT,INSERT ON TABLE knowledge.issue_draft_origins TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE knowledge.knowledge TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE knowledge.knowledge_reuse TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE knowledge.knowledge_sources TO ekl_app;

GRANT SELECT,INSERT ON TABLE knowledge.knowledge_version_edits TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE knowledge.knowledge_versions TO ekl_app;

GRANT SELECT ON TABLE knowledge.review_due_items TO ekl_app;

GRANT SELECT,INSERT ON TABLE knowledge.reviews TO ekl_app;

GRANT SELECT,INSERT ON TABLE knowledge.sharing_reviews TO ekl_app;

GRANT SELECT,INSERT ON TABLE knowledge.submissions TO ekl_app;

GRANT SELECT,INSERT,UPDATE ON TABLE ops.active_pipeline TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE knowledge.v_search_candidates TO ekl_app;

GRANT SELECT ON TABLE knowledge.v_searchable_chunks TO ekl_app;

GRANT SELECT,INSERT ON TABLE ops.artifact_edges TO ekl_app;

GRANT SELECT ON TABLE ops.artifact_relation_rules TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE ops.artifacts TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE ops.feedback TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE ops.idempotency_keys TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE ops.model_versions TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE ops.outbox TO ekl_app;

GRANT SELECT,INSERT ON TABLE ops.pipeline_activations TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE ops.pipeline_runs TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE ops.pipeline_steps TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE ops.pipeline_versions TO ekl_app;

GRANT SELECT,INSERT ON TABLE ops.prompt_versions TO ekl_app;

GRANT SELECT,INSERT ON TABLE ops.rag_request_acls TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE ops.rag_request_sources TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE ops.rag_requests TO ekl_app;

GRANT SELECT,INSERT,DELETE,UPDATE ON TABLE ops.scheduled_locks TO ekl_app;
