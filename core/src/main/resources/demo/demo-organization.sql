-- Development-only demo organization (EKL_DEMO_ENABLED=true). All names and data are synthetic.
-- Loaded once by com.ekl.core.demo.DemoSeedRunner when the organization does not exist yet.
-- Passwords are not stored here; the runner hashes EKL_DEMO_PASSWORD for every demo account.

INSERT INTO iam.organizations (id, name) VALUES ('90000000-0000-0000-0000-000000000001', 'EKL 시연 조직');
-- [S072] duty: what the department does, sent with it as a VOC triage candidate (prompt voc-triage-v3)
INSERT INTO iam.departments (id, organization_id, name, duty) VALUES
    ('90000000-0000-0000-0000-000000000002', '90000000-0000-0000-0000-000000000001', '고객지원팀',
     '고객 문의·불만 접수 창구. 상담원 응대 품질, 고객센터 운영 시간·연결, 회원 가입·이용 방법 같은 일반 안내'),
    ('90000000-0000-0000-0000-000000000003', '90000000-0000-0000-0000-000000000001', '개발팀',
     '웹·앱 화면과 기능을 만들고 고침. 앱 오류·버그, 새 기능·화면 개선, 기능 추가 계획'),
    ('90000000-0000-0000-0000-000000000004', '90000000-0000-0000-0000-000000000001', '운영팀',
     '서버·서비스 가동 관리. 접속 장애·느려짐, 정기 점검 일정과 공지, 서비스 정책·이벤트 운영'),
    ('90000000-0000-0000-0000-000000000005', '90000000-0000-0000-0000-000000000001', '영업팀',
     '법인·단체 고객과 거래처. 대량·단체 구매 견적과 할인, 입점·납품 업체 등록과 계약');

INSERT INTO iam.persons (id, display_name) VALUES
    ('90000000-0000-0000-0000-000000000011', '김지원'),
    ('90000000-0000-0000-0000-000000000012', '박서준'),
    ('90000000-0000-0000-0000-000000000013', '이하늘'),
    ('90000000-0000-0000-0000-000000000014', '최운영'),
    ('90000000-0000-0000-0000-000000000015', '정영업');
INSERT INTO iam.users (id, organization_id, login, display_name, person_id) VALUES
    ('90000000-0000-0000-0000-000000000021', '90000000-0000-0000-0000-000000000001', '00101', '김지원', '90000000-0000-0000-0000-000000000011'),
    ('90000000-0000-0000-0000-000000000022', '90000000-0000-0000-0000-000000000001', '00102', '박서준', '90000000-0000-0000-0000-000000000012'),
    ('90000000-0000-0000-0000-000000000023', '90000000-0000-0000-0000-000000000001', '00103', '이하늘', '90000000-0000-0000-0000-000000000013'),
    ('90000000-0000-0000-0000-000000000024', '90000000-0000-0000-0000-000000000001', '00104', '최운영', '90000000-0000-0000-0000-000000000014'),
    ('90000000-0000-0000-0000-000000000025', '90000000-0000-0000-0000-000000000001', '00105', '정영업', '90000000-0000-0000-0000-000000000015');
INSERT INTO iam.employments (id, person_id, organization_id, employee_no, clearance_level) VALUES
    ('90000000-0000-0000-0000-000000000031', '90000000-0000-0000-0000-000000000011', '90000000-0000-0000-0000-000000000001', '00101', 3),
    ('90000000-0000-0000-0000-000000000032', '90000000-0000-0000-0000-000000000012', '90000000-0000-0000-0000-000000000001', '00102', 3),
    ('90000000-0000-0000-0000-000000000033', '90000000-0000-0000-0000-000000000013', '90000000-0000-0000-0000-000000000001', '00103', 3),
    ('90000000-0000-0000-0000-000000000034', '90000000-0000-0000-0000-000000000014', '90000000-0000-0000-0000-000000000001', '00104', 3),
    ('90000000-0000-0000-0000-000000000035', '90000000-0000-0000-0000-000000000015', '90000000-0000-0000-0000-000000000001', '00105', 2);
INSERT INTO iam.assignments (id, employment_id, organization_id, department_id, assignment_type) VALUES
    ('90000000-0000-0000-0000-000000000041', '90000000-0000-0000-0000-000000000031', '90000000-0000-0000-0000-000000000001', '90000000-0000-0000-0000-000000000002', 'PRIMARY'),
    ('90000000-0000-0000-0000-000000000042', '90000000-0000-0000-0000-000000000032', '90000000-0000-0000-0000-000000000001', '90000000-0000-0000-0000-000000000003', 'PRIMARY'),
    ('90000000-0000-0000-0000-000000000043', '90000000-0000-0000-0000-000000000033', '90000000-0000-0000-0000-000000000001', '90000000-0000-0000-0000-000000000002', 'PRIMARY'),
    ('90000000-0000-0000-0000-000000000044', '90000000-0000-0000-0000-000000000034', '90000000-0000-0000-0000-000000000001', '90000000-0000-0000-0000-000000000004', 'PRIMARY'),
    ('90000000-0000-0000-0000-000000000045', '90000000-0000-0000-0000-000000000035', '90000000-0000-0000-0000-000000000001', '90000000-0000-0000-0000-000000000005', 'PRIMARY');

INSERT INTO iam.principals (id, organization_id, kind, department_id) VALUES
    ('90000000-0000-0000-0000-000000000052', '90000000-0000-0000-0000-000000000001', 'DEPARTMENT', '90000000-0000-0000-0000-000000000002'),
    ('90000000-0000-0000-0000-000000000053', '90000000-0000-0000-0000-000000000001', 'DEPARTMENT', '90000000-0000-0000-0000-000000000003'),
    ('90000000-0000-0000-0000-000000000054', '90000000-0000-0000-0000-000000000001', 'DEPARTMENT', '90000000-0000-0000-0000-000000000004'),
    ('90000000-0000-0000-0000-000000000055', '90000000-0000-0000-0000-000000000001', 'DEPARTMENT', '90000000-0000-0000-0000-000000000005');

-- Roles: worker (VOC·Case·document·knowledge drafting), approver (agreement·final approval), operator (operations).
INSERT INTO iam.roles (id, code) VALUES
    ('90000000-0000-0000-0000-000000000061', 'DEMO_WORKER'),
    ('90000000-0000-0000-0000-000000000062', 'DEMO_APPROVER'),
    ('90000000-0000-0000-0000-000000000063', 'DEMO_OPERATOR');
INSERT INTO iam.role_permissions (role_id, permission_code)
SELECT '90000000-0000-0000-0000-000000000061', p FROM unnest(array['READ','SEARCH','WRITE','COMMENT','DECIDE','CREATE',
    'SUBMIT','ACKNOWLEDGE','DOWNLOAD','DOCUMENT_UPLOAD','DOCUMENT_MANAGE','MANAGE_ACL','VOICE_INTAKE_CREATE',
    'VOICE_INTAKE_IMPORT','VOICE_TRIAGE','READ_RAW']) p;
INSERT INTO iam.role_permissions (role_id, permission_code)
SELECT '90000000-0000-0000-0000-000000000062', p FROM unnest(array['READ','SEARCH','COMMENT','APPROVE','PUBLISH',
    'DISTRIBUTE','ACKNOWLEDGE','RETIRE']) p;
INSERT INTO iam.role_permissions (role_id, permission_code)
SELECT '90000000-0000-0000-0000-000000000063', p FROM unnest(array['READ','RETRY_JOB','MANAGE_POLICY','MANAGE_IDENTITY',
    'MANAGE_PIPELINE','DISTRIBUTE']) p;
INSERT INTO iam.role_bindings (assignment_id, role_id) VALUES
    ('90000000-0000-0000-0000-000000000041', '90000000-0000-0000-0000-000000000061'),
    ('90000000-0000-0000-0000-000000000042', '90000000-0000-0000-0000-000000000061'),
    ('90000000-0000-0000-0000-000000000042', '90000000-0000-0000-0000-000000000062'),
    ('90000000-0000-0000-0000-000000000043', '90000000-0000-0000-0000-000000000062'),
    ('90000000-0000-0000-0000-000000000044', '90000000-0000-0000-0000-000000000061'),
    ('90000000-0000-0000-0000-000000000044', '90000000-0000-0000-0000-000000000062'),
    ('90000000-0000-0000-0000-000000000044', '90000000-0000-0000-0000-000000000063'),
    ('90000000-0000-0000-0000-000000000045', '90000000-0000-0000-0000-000000000061');

-- Organization default templates (department_id NULL), applied through one recorded policy change.
INSERT INTO iam.policy_change_requests (id, organization_id, target_user_id, change_type, is_expansion,
    expected_revision, change_hash, payload, reason, requested_by, state, applied_at)
VALUES ('90000000-0000-0000-0000-000000000070', '90000000-0000-0000-0000-000000000001',
    '90000000-0000-0000-0000-000000000024', 'POLICY_TEMPLATE', false, 1, sha256('ekl-demo-templates'), '{}',
    '시연 조직 기본 권한 템플릿', '90000000-0000-0000-0000-000000000024', 'APPLIED', now());

INSERT INTO iam.policy_templates (id, organization_id, department_id, resource_type, classification_level, sharing_scope,
    department_scope_mode, customer_scope_mode, project_scope_mode, inherit_acl, status, policy_change_id,
    created_by, activated_at)
SELECT t.id::uuid, '90000000-0000-0000-0000-000000000001', NULL, t.kind, t.level, 'DEPARTMENT', 'NOT_APPLICABLE',
    'NOT_APPLICABLE', 'NOT_APPLICABLE', true, 'ACTIVE', '90000000-0000-0000-0000-000000000070',
    '90000000-0000-0000-0000-000000000024', now()
FROM (VALUES
    ('90000000-0000-0000-0000-000000000081', 'FOLDER', 1), ('90000000-0000-0000-0000-000000000082', 'FOLDER', 2),
    ('90000000-0000-0000-0000-000000000083', 'DOCUMENT', 1), ('90000000-0000-0000-0000-000000000084', 'DOCUMENT', 2),
    ('90000000-0000-0000-0000-000000000085', 'ISSUE', 3),
    ('90000000-0000-0000-0000-000000000087', 'KNOWLEDGE_VERSION', 1),
    ('90000000-0000-0000-0000-000000000088', 'KNOWLEDGE_VERSION', 2),
    ('90000000-0000-0000-0000-000000000089', 'KNOWLEDGE_VERSION', 3)) t(id, kind, level);

-- Folders and documents: the owner department manages; other departments get access only by explicit rules.
INSERT INTO iam.policy_template_entries (template_id, subject_kind, action, effect)
SELECT t.id, 'OWNER_DEPARTMENT', a, 'ALLOW'
FROM (VALUES ('90000000-0000-0000-0000-000000000081'::uuid), ('90000000-0000-0000-0000-000000000082'),
             ('90000000-0000-0000-0000-000000000083'), ('90000000-0000-0000-0000-000000000084')) t(id)
CROSS JOIN unnest(array['READ','SEARCH','WRITE','DOWNLOAD','DOCUMENT_MANAGE','MANAGE_ACL']) a;

-- VOC issue (ADR18): the receiving department reads the cleaned text and the original; after triage the main
-- department processes it and related departments work through their task projection only.
INSERT INTO iam.policy_template_entries (template_id, subject_kind, action, effect) VALUES
    ('90000000-0000-0000-0000-000000000085', 'RECEIVED_DEPARTMENT', 'READ', 'ALLOW'),
    ('90000000-0000-0000-0000-000000000085', 'RECEIVED_DEPARTMENT', 'READ_RAW', 'ALLOW'),
    ('90000000-0000-0000-0000-000000000085', 'PRIMARY_DEPARTMENT', 'READ', 'ALLOW'),
    ('90000000-0000-0000-0000-000000000085', 'PRIMARY_DEPARTMENT', 'WRITE', 'ALLOW'),
    ('90000000-0000-0000-0000-000000000085', 'PRIMARY_DEPARTMENT', 'DECIDE', 'ALLOW'),
    ('90000000-0000-0000-0000-000000000085', 'TASK_DEPARTMENTS', 'READ', 'ALLOW'),
    ('90000000-0000-0000-0000-000000000085', 'TASK_DEPARTMENTS', 'COMMENT', 'ALLOW');

-- Knowledge: owner department manages the lifecycle.
INSERT INTO iam.policy_template_entries (template_id, subject_kind, action, effect)
SELECT t.id, 'OWNER_DEPARTMENT', a, 'ALLOW'
FROM (VALUES ('90000000-0000-0000-0000-000000000087'::uuid), ('90000000-0000-0000-0000-000000000088'),
             ('90000000-0000-0000-0000-000000000089')) t(id)
CROSS JOIN unnest(array['READ','SEARCH','WRITE','SUBMIT','APPROVE','PUBLISH','DISTRIBUTE','ACKNOWLEDGE','RETIRE']) a;

-- Demo choice: development and operations agree on Case knowledge of customer support, so they need independent
-- read access to the VOC issue and the knowledge version. This is an explicit organization rule, not a side
-- effect of collaboration.
INSERT INTO iam.policy_template_entries (template_id, subject_kind, principal_id, action, effect)
SELECT t.id, 'PRINCIPAL', p.id, 'READ', 'ALLOW'
FROM (VALUES ('90000000-0000-0000-0000-000000000085'::uuid),
             ('90000000-0000-0000-0000-000000000087'), ('90000000-0000-0000-0000-000000000088'),
             ('90000000-0000-0000-0000-000000000089')) t(id)
CROSS JOIN (VALUES ('90000000-0000-0000-0000-000000000053'::uuid), ('90000000-0000-0000-0000-000000000054')) p(id);

-- Development pipeline: hashed dummy embeddings (pgvector) and the dummy generator until a local LLM is connected.
INSERT INTO ops.model_versions (id, role, name, local_path, checksum, runtime, embedding_dim) VALUES
    ('90000000-0000-0000-0000-000000000091', 'EMBEDDING', '개발용 해시 임베딩', 'builtin:/dummy-hash', 'demo-embedding', 'ekl-dummy-hash-v1', 64),
    ('90000000-0000-0000-0000-000000000092', 'GENERATION', '더미 생성', 'builtin:/dummy', 'demo-generation', 'dummy', NULL);
INSERT INTO ops.pipeline_versions (id, code, parser_config, chunk_config, embedding_model_id, generation_model_id,
    prompt_id, index_namespace, config_hash)
VALUES ('90000000-0000-0000-0000-000000000093', 'demo-v1', '{}', '{"max_chars":1000}',
    '90000000-0000-0000-0000-000000000091', '90000000-0000-0000-0000-000000000092', 'content-search-v1', 'demo-v1',
    sha256('ekl-demo-pipeline-v1'));
INSERT INTO eval.eval_sets (id, task, split, version, fixtures_hash)
VALUES ('90000000-0000-0000-0000-000000000094', 'ACL_LEAK', 'HOLDOUT', 1, sha256('ekl-demo-eval-set'));
INSERT INTO eval.eval_runs (id, eval_set_id, pipeline_version_id, environment_json, acl_leak_count, security_passed,
    verdict, gate_criteria, started_by, finished_at)
VALUES ('90000000-0000-0000-0000-000000000095', '90000000-0000-0000-0000-000000000094',
    '90000000-0000-0000-0000-000000000093', '{"note":"demo seed"}', 0, true, 'PASS', '{"acl_leak_max":0}',
    '90000000-0000-0000-0000-000000000024', now());
INSERT INTO ops.pipeline_activations (id, organization_id, pipeline_version_id, kind, gate_eval_run_id, reason,
    actor_account_id)
VALUES ('90000000-0000-0000-0000-000000000096', '90000000-0000-0000-0000-000000000001',
    '90000000-0000-0000-0000-000000000093', 'ACTIVATE', '90000000-0000-0000-0000-000000000095', '시연 초기 구성',
    '90000000-0000-0000-0000-000000000024');
INSERT INTO ops.active_pipeline (organization_id, pipeline_version_id, switched_by, activation_id)
VALUES ('90000000-0000-0000-0000-000000000001', '90000000-0000-0000-0000-000000000093',
    '90000000-0000-0000-0000-000000000024', '90000000-0000-0000-0000-000000000096');
