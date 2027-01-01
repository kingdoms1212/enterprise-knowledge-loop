# common-acl 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph Controller["Controller"]
    n0["EmergencyAccessController"]
    n1["NoReaderController"]
    n2["PolicyChangeController"]
  end
  subgraph Service["Service"]
    n3["EmergencyAccessService"]
    n4["NoReaderService"]
    n5["PolicyChangeService"]
    n6["PolicyGraphCheckService"]
  end
  subgraph BLO["BLO"]
    n7["AccessHandOverBlo"]
    n8["AclBlo"]
    n9["AuthorizationBlo"]
    n10["EmergencyAccessBlo"]
    n11["NoReaderBlo"]
    n12["PolicyChangeBlo"]
    n13["PolicyGraphBlo"]
    n14["PolicyRegistrationBlo"]
  end
  subgraph DAO["DAO"]
    n15["AclDao"]
    n16["AclRuleDao"]
    n17["AuthorizationDao"]
    n18["EmergencyAccessDao"]
    n19["IndexPolicyPort"]
    n20["NoReaderDao"]
    n21["NoReaderQueryDao"]
    n22["PolicyChangeDao"]
    n23["PolicyChangeQueryDao"]
    n24["PolicyGraphDao"]
    n25["PolicyRegistrationDao"]
  end
  subgraph worker["작업자"]
    n26["NoReaderScheduler"]
    n27["PolicyGraphCheckScheduler"]
  end
  subgraph other["다른 영역"]
    n28["AuditDao"]
    n29["CommandBlo"]
  end
  n7 --> n15
  n7 --> n16
  n7 --> n28
  n7 --> n19
  n7 --> n11
  n7 --> n23
  n7 --> n24
  n8 --> n15
  n9 --> n17
  n10 --> n15
  n10 --> n16
  n10 --> n28
  n10 --> n9
  n10 --> n29
  n10 --> n18
  n10 --> n19
  n10 --> n23
  n10 --> n24
  n0 --> n3
  n3 --> n10
  n11 --> n28
  n11 --> n9
  n11 --> n29
  n11 --> n20
  n11 --> n21
  n1 --> n4
  n26 --> n4
  n4 --> n11
  n12 --> n15
  n12 --> n16
  n12 --> n28
  n12 --> n9
  n12 --> n29
  n12 --> n19
  n12 --> n11
  n12 --> n22
  n12 --> n23
  n12 --> n24
  n12 --> n25
  n2 --> n5
  n5 --> n12
  n13 --> n24
  n27 --> n6
  n6 --> n13
  n14 --> n15
  n14 --> n16
  n14 --> n28
  n14 --> n24
  n14 --> n25
```

## 한눈에

| 계층 | 수 |
|---|---|
| Controller | 3 |
| Service | 4 |
| BLO | 8 |
| DAO | 11 |
| 작업자 | 2 |

## Controller

### EmergencyAccessController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/common/acl/controller/EmergencyAccessController.java`](../../core/src/main/java/com/ekl/common/acl/controller/EmergencyAccessController.java)
- 주입받는 것: `EmergencyAccessService`
- 기본 경로: `/api/v1/emergency-access-requests`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| POST `/api/v1/emergency-access-requests` | request | EmergencyAccessRequest | CommandResult | - |
| GET `/api/v1/emergency-access-requests` | list | - | List<EmergencyAccessItemResponse> | - |
| POST `/api/v1/emergency-access-requests/{id}/decision` | decide | EmergencyAccessDecisionRequest | CommandResult | - |
| POST `/api/v1/emergency-access-requests/{id}/revoke` | revoke | EmergencyAccessCloseRequest | CommandResult | - |
| POST `/api/v1/emergency-access-requests/{id}/cancel` | cancel | EmergencyAccessCloseRequest | CommandResult | - |

### NoReaderController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/common/acl/controller/NoReaderController.java`](../../core/src/main/java/com/ekl/common/acl/controller/NoReaderController.java)
- 주입받는 것: `NoReaderService`
- 기본 경로: `/api/v1/admin/no-reader-items`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| GET `/api/v1/admin/no-reader-items` | list | - | List<NoReaderItemResponse> | - |
| POST `/api/v1/admin/no-reader-items/{id}/resolve` | resolve | NoReaderResolveRequest | CommandResult | - |

### PolicyChangeController

- 계층: Controller
- 원본: [`core/src/main/java/com/ekl/common/acl/controller/PolicyChangeController.java`](../../core/src/main/java/com/ekl/common/acl/controller/PolicyChangeController.java)
- 주입받는 것: `PolicyChangeService`
- 기본 경로: `/api/v1`

| API | 메서드 | 받는 것 | 돌려주는 것 | 설명 |
|---|---|---|---|---|
| GET `/api/v1RESOURCE + ` | rules | - | PolicyChangeViewResponse | - |
| POST `/api/v1RESOURCE + ` | preview | PolicyChangeEditRequest | PolicyChangePreviewResponse | - |
| POST `/api/v1RESOURCE + ` | apply | PolicyChangeApplyRequest | ResponseEntity<PolicyChangeResultResponse> | - |
| POST `/api/v1RESOURCE + ` | move | PolicyChangeMoveRequest | ResponseEntity<PolicyChangeResultResponse> | - |
| GET `/api/v1/policy-change-requests` | pending | - | List<PolicyChangePendingResponse> | - |
| POST `/api/v1/policy-change-requests/{id}/decision` | decide | PolicyChangeDecisionRequest | PolicyChangePendingResponse | - |

## Service

### EmergencyAccessService / EmergencyAccessServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/common/acl/service/EmergencyAccessService.java`](../../core/src/main/java/com/ekl/common/acl/service/EmergencyAccessService.java)
- 주입받는 것: `EmergencyAccessBlo`, `CurrentSession`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `request(RequestActor, EmergencyAccess.Request)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, Unavailable 503, Unprocessable 422 |
| `list(RequestActor, String)` | List<EmergencyAccess.Item> | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | - |
| `decide(RequestActor, UUID, EmergencyAccess.Decision)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |
| `revoke(RequestActor, UUID, EmergencyAccess.Close)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404 |
| `cancel(RequestActor, UUID, EmergencyAccess.Close)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404 |

### NoReaderService / NoReaderServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/common/acl/service/NoReaderService.java`](../../core/src/main/java/com/ekl/common/acl/service/NoReaderService.java)
- 주입받는 것: `NoReaderBlo`, `CurrentSession`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `organizations()` | List<UUID> | - | 있음 (readOnly = true) | - |
| `daily(UUID)` | int | - | 규칙 (쓰기) | - |
| `list(RequestActor)` | List<NoReader.Item> | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | - |
| `resolve(RequestActor, UUID, NoReader.Resolve)` | CommandResult | - | 규칙 (쓰기) | Conflict 409, NotFound 404, Unavailable 503, Unprocessable 422 |

### PolicyChangeService / PolicyChangeServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/common/acl/service/PolicyChangeService.java`](../../core/src/main/java/com/ekl/common/acl/service/PolicyChangeService.java)
- 주입받는 것: `PolicyChangeBlo`, `CurrentSession`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `view(RequestActor, String, UUID)` | PolicyChange.View | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | NotFound 404 |
| `preview(RequestActor, String, UUID, PolicyChange.Edit)` | PolicyChange.Preview | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | Conflict 409, NotFound 404, Unprocessable 422 |
| `apply(RequestActor, String, UUID, PolicyChange.Apply)` | PolicyChange.Result | - | 규칙 (쓰기) | Conflict 409, NotFound 404, Unprocessable 422 |
| `move(RequestActor, String, UUID, PolicyChange.Move)` | PolicyChange.Result | - | 규칙 (쓰기) | Conflict 409, NotFound 404, Unprocessable 422 |
| `pending(RequestActor)` | List<PolicyChange.Pending> | - | 있음 (readOnly = true, isolation = REPEATABLE_READ) | Forbidden 403 |
| `decide(RequestActor, UUID, PolicyChange.Decision)` | PolicyChange.Pending | - | 규칙 (쓰기) | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |

### PolicyGraphCheckService / PolicyGraphCheckServiceImpl

- 계층: Service
- 원본: [`core/src/main/java/com/ekl/common/acl/service/PolicyGraphCheckService.java`](../../core/src/main/java/com/ekl/common/acl/service/PolicyGraphCheckService.java)
- 역할: Compares the two search lookup tables (resource_policy_paths, resource_dependency_closure) with the ledger and rewrites the rows of any resource that differs.
- 주입받는 것: `PolicyGraphBlo`

| 메서드 | 돌려주는 것 | 설명 | 트랜잭션 | 업무 예외 |
|---|---|---|---|---|
| `Result(int, int)` | record | - | 규칙 (쓰기) | - |
| `checkAndRepair()` | Result | - | 규칙 (쓰기) | - |

## BLO

### AccessHandOverBlo / AccessHandOverBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/acl/blo/AccessHandOverBlo.java`](../../core/src/main/java/com/ekl/common/acl/blo/AccessHandOverBlo.java)
- 주입받는 것: `PolicyChangeQueryDao`, `AclDao`, `AclRuleDao`, `IndexPolicyPort`, `AuditDao`, `PolicyGraphDao`, `NoReaderBlo`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `person(UUID, UUID)` | Optional<UUID> | - | - |
| `authorIsPerson(UUID, UUID)` | boolean | - | - |
| `handOver(SessionContext, UUID, UUID, UUID, List<UUID>)` | void | Design 7.8.3: rules that named the abolished department now name the successor, so transferred material keeps a reader once the abolished department's assignments end. | - |
| `audit(SessionContext, UUID, String, String, String)` | void | - | - |

### AclBlo / AclBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/acl/blo/AclBlo.java`](../../core/src/main/java/com/ekl/common/acl/blo/AclBlo.java)
- 주입받는 것: `AclDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `findReadable(UUID, ReadScope)` | Optional<AclPolicy> | The row id under a permission decision made for that same resource (empty for another resource). | - |

### AuthorizationBlo / AuthorizationBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/acl/blo/AuthorizationBlo.java`](../../core/src/main/java/com/ekl/common/acl/blo/AuthorizationBlo.java)
- 주입받는 것: `AuthorizationDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `readableScopes(SessionContext, List<UUID>, String)` | Map<UUID, ResourceReadScope> | - | - |
| `searchableScopes(SessionContext, List<UUID>, String)` | List<ResourceSearchScope> | - | - |
| `searchFilter(SessionContext)` | SearchFilter | Values for list and search SQL (ADR15); searchableScopes stays for checks of a few known resources. | - |
| `readFilter(SessionContext)` | ReadFilter | READ values for list SQL (BaseDao.findBySearch, readableBy): one query instead of a check per candidate. | - |
| `actionFilter(SessionContext, String)` | ReadFilter | The same for another action (normal grants only), e.g. | - |
| `checkRead(SessionContext, UUID, String)` | AccessDecision | - | - |
| `check(SessionContext, UUID, String, String)` | AccessDecision | - | - |
| `allowsTaskAccess(SessionContext, UUID, UUID, String)` | boolean | - | - |
| `hasRole(SessionContext, String, UUID)` | boolean | - | - |

### EmergencyAccessBlo / EmergencyAccessBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/acl/blo/EmergencyAccessBlo.java`](../../core/src/main/java/com/ekl/common/acl/blo/EmergencyAccessBlo.java)
- 역할: CR87·CR88: request needs EMERGENCY_ACCESS_REQUEST and clearance at or above the resource level; decisions need EMERGENCY_ACCESS_APPROVE and a different person.
- 주입받는 것: `AuthorizationBlo`, `CommandBlo`, `EmergencyAccessDao`, `PolicyChangeQueryDao`, `AclDao`, `AclRuleDao`, `PrincipalDirectory`, `ClearanceDirectory`, `IndexPolicyPort`, `AuditDao`, `PolicyGraphDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `request(SessionContext, EmergencyAccess.Request)` | CommandResult | - | Conflict 409, Forbidden 403, Unavailable 503, Unprocessable 422 |
| `list(SessionContext, String)` | List<EmergencyAccess.Item> | - | - |
| `decide(SessionContext, UUID, EmergencyAccess.Decision)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |
| `revoke(SessionContext, UUID, EmergencyAccess.Close)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404 |
| `cancel(SessionContext, UUID, EmergencyAccess.Close)` | CommandResult | - | Conflict 409, Forbidden 403, NotFound 404 |

### NoReaderBlo / NoReaderBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/acl/blo/NoReaderBlo.java`](../../core/src/main/java/com/ekl/common/acl/blo/NoReaderBlo.java)
- 역할: CR86: detection runs when an ACL is replaced, when an organization change is applied and once a day, never when the list opens.
- 주입받는 것: `AuthorizationBlo`, `CommandBlo`, `NoReaderDao`, `NoReaderQueryDao`, `AuditDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `check(UUID, List<UUID>, String, UUID)` | int | Runs inside the caller's transaction after an ACL replacement or organization change. | - |
| `organizations()` | List<UUID> | - | - |
| `daily(UUID)` | int | - | - |
| `list(SessionContext)` | List<NoReader.Item> | - | - |
| `resolve(SessionContext, UUID, NoReader.Resolve)` | CommandResult | - | Conflict 409, NotFound 404, Unavailable 503, Unprocessable 422 |

### PolicyChangeBlo / PolicyChangeBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/acl/blo/PolicyChangeBlo.java`](../../core/src/main/java/com/ekl/common/acl/blo/PolicyChangeBlo.java)
- 주입받는 것: `AuthorizationBlo`, `CommandBlo`, `PolicyChangeDao`, `PolicyChangeQueryDao`, `AclDao`, `AclRuleDao`, `FolderPlacement`, `DocumentPlacement`, `IndexPolicyPort`, `AuditDao`, `PolicyRegistrationDao`, `JsonMapper`, `NoReaderBlo`, `PolicyGraphDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `view(SessionContext, String, UUID)` | PolicyChange.View | - | NotFound 404 |
| `preview(SessionContext, String, UUID, PolicyChange.Edit)` | PolicyChange.Preview | - | Conflict 409, NotFound 404, Unprocessable 422 |
| `apply(SessionContext, String, UUID, PolicyChange.Apply)` | PolicyChange.Result | - | Conflict 409, NotFound 404, Unprocessable 422 |
| `move(SessionContext, String, UUID, PolicyChange.Move)` | PolicyChange.Result | - | Conflict 409, NotFound 404, Unprocessable 422 |
| `pending(SessionContext)` | List<PolicyChange.Pending> | - | Forbidden 403 |
| `decide(SessionContext, UUID, PolicyChange.Decision)` | PolicyChange.Pending | - | Conflict 409, Forbidden 403, NotFound 404, Unprocessable 422 |

### PolicyGraphBlo / PolicyGraphBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/acl/blo/PolicyGraphBlo.java`](../../core/src/main/java/com/ekl/common/acl/blo/PolicyGraphBlo.java)
- 역할: Search lookup tables (resource_policy_paths, resource_dependency_closure) derived from the policy ledger.
- 주입받는 것: `PolicyGraphDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `refreshDependencies(Collection<UUID>)` | void | - | - |
| `checkAndRepair()` | PolicyGraphDrift | A drift means a change path forgot to refresh the tables, so it is logged as an error. | - |

### PolicyRegistrationBlo / PolicyRegistrationBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/acl/blo/PolicyRegistrationBlo.java`](../../core/src/main/java/com/ekl/common/acl/blo/PolicyRegistrationBlo.java)
- 주입받는 것: `PolicyRegistrationDao`, `AclDao`, `AclRuleDao`, `AuditDao`, `PolicyGraphDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `preview(ResourcePolicyRegistration)` | RegistrationPolicyPreview | - | Conflict 409, Unprocessable 422 |
| `register(ResourcePolicyRegistration)` | void | - | Conflict 409, Unprocessable 422 |
| `rehome(ResourcePolicyRegistration)` | void | Moves a template-origin policy to a new owner department (an issue's main department at triage, ADR18): picks that department's template for the current classification and rebuilds the ACL with the given relation subjects. | Conflict 409, Unprocessable 422 |

## DAO

### AclDao / AclDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/acl/dao/AclDao.java`](../../core/src/main/java/com/ekl/common/acl/dao/AclDao.java)
- 역할: The owner of resource policies (iam.resource_policies), their scope values and the secured resource ledger (iam.secured_resources): registration, template and ACL changes, moves between departments and policy locks.
- 주입받는 것: `JdbcClient`
- 소유 표: iam.resource_policies
- Base: BaseDao
- [고유 SQL]: 4곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `registerResource(ResourcePolicyRegistration)` | void | - | - |
| `inherit(ResourcePolicyRegistration)` | boolean | - | - |
| `assignTemplate(ResourcePolicyRegistration, PolicyRegistrationTemplate, UUID, byte[])` | void | - | - |
| `lockTemplatePolicy(UUID, UUID)` | Optional<TemplatePolicy> | - | - |
| `moveTemplate(ResourcePolicyRegistration, PolicyRegistrationTemplate, UUID, byte[])` | void | Switches owner department, template and ACL of an existing template-origin policy in one update. | - |
| `updatePolicy(UUID, UUID, UUID, String, boolean, UUID, String)` | void | - | - |
| `lockTarget(UUID, UUID)` | Optional<EmergencyAccessTarget> | Locks the resource policy row; the caller already holds the organization gate. | - |
| `policyAcl(UUID, UUID)` | Optional<UUID> | - | - |
| `transferBySuccession(UUID, UUID)` | void | Moves policies of resources owned by source into successor (department succession items). | - |
| `ownedBy(UUID, UUID)` | List<AclResource> | Policies the department owns (resource, revision, classification), for a succession impact. | - |
| `touch(UUID, long)` | void | One step newer after a change of the resource's own row (folder rename): same version check as the row. | - |

### AclRuleDao / AclRuleDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/acl/dao/AclRuleDao.java`](../../core/src/main/java/com/ekl/common/acl/dao/AclRuleDao.java)
- 역할: The owner of ACL rule sets (iam.acls) and their rules (iam.aces).
- 주입받는 것: `JdbcClient`, `JsonMapper`
- 소유 표: iam.acls
- Base: BaseDao
- [고유 SQL]: 1곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `store(UUID, UUID, String, byte[])` | UUID | The rule set with this canonical content, added when it is not stored yet. | - |
| `addRule(UUID, UUID, String, String, UUID)` | void | A rule valid from the start of time (registration rules). | - |
| `writeAcl(SessionContext, List<PolicyChange.Rule>)` | UUID | The rule set of an edited ACL (ACL-EDIT-v1 hash of the rules). | - |
| `writeEmergencyAcl(UUID, UUID, List<EmergencyAccessEntry>)` | UUID | The rule set with emergency rows (ACL-EMERGENCY-v1 hash of the entries). | - |
| `entries(UUID)` | List<EmergencyAccessEntry> | All rows of the ACL, emergency rows included. | - |

### AuthorizationDao / AuthorizationDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/acl/dao/AuthorizationDao.java`](../../core/src/main/java/com/ekl/common/acl/dao/AuthorizationDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: 없음
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `loadSubject(SessionContext)` | Optional<AuthorizationSubject> | - | - |
| `loadPrincipals(SessionContext, AuthorizationSubject)` | List<UUID> | - | - |
| `loadActions(UUID)` | List<String> | - | - |
| `loadSubjectScopes(SessionContext)` | List<AuthorizationDimensionValue> | - | - |
| `loadPolicy(UUID, UUID)` | Optional<AuthorizationPolicy> | - | - |
| `loadRules(UUID, UUID, String)` | List<AuthorizationRule> | - | - |
| `loadPolicyScopes(UUID)` | List<AuthorizationDimensionValue> | - | - |
| `hasTaskGrant(UUID, UUID, UUID, UUID, String)` | boolean | - | - |
| `loadDependencies(UUID)` | List<AuthorizationDependency> | - | - |
| `loadPolicies(UUID, List<UUID>)` | Map<UUID, AuthorizationPolicy> | Batch forms of the loads above for evaluating many resources at once (review P2-7). | - |
| `loadRulesFor(UUID, List<UUID>, List<String>)` | Map<String, List<AuthorizationRule>> | Keyed by "aclId\\|action". | - |
| `loadPolicyScopesFor(List<UUID>)` | Map<UUID, List<AuthorizationDimensionValue>> | - | - |
| `loadDependenciesFor(List<UUID>)` | Map<UUID, List<AuthorizationDependency>> | - | - |
| `loadAces(UUID, Collection<UUID>, Collection<String>)` | List<AuthorizationAce> | Current ACEs that name one of the principals, for the given actions (search filter). | - |
| `loadEpoch(UUID)` | long | - | - |

### EmergencyAccessDao / EmergencyAccessDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/acl/dao/EmergencyAccessDao.java`](../../core/src/main/java/com/ekl/common/acl/dao/EmergencyAccessDao.java)
- 역할: The owner of emergency access grants.
- 주입받는 것: `JdbcClient`
- 소유 표: iam.emergency_access_grants
- Base: BaseDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `create(UUID, UUID, UUID, String, int)` | UUID | - | - |
| `lock(UUID, UUID)` | Optional<EmergencyAccessGrantDetail> | - | - |
| `list(UUID, UUID, String)` | List<EmergencyAccessGrantDetail> | - | - |
| `approve(EmergencyAccessGrantDetail, UUID, String, OffsetDateTime, OffsetDateTime)` | void | - | - |
| `reject(EmergencyAccessGrantDetail, UUID, String)` | void | - | - |
| `revoke(EmergencyAccessGrantDetail, UUID, String)` | void | - | - |
| `cancel(EmergencyAccessGrantDetail)` | void | - | - |

### IndexPolicyPort / DocumentIndexDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/acl/port/IndexPolicyPort.java`](../../core/src/main/java/com/ekl/common/acl/port/IndexPolicyPort.java)
- 역할: The search index keeps a copy of each document's policy (revision, hash, ACL) in its index revision and chunks.
- 주입받는 것: `JdbcClient`, `JsonMapper`
- 소유 표: knowledge.index_revisions
- Base: BaseDao
- [고유 SQL]: 9곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `syncPolicies(UUID, List<UUID>)` | void | The active index revision and chunks of these documents take their current policy. | - |

### NoReaderDao / NoReaderDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/acl/dao/NoReaderDao.java`](../../core/src/main/java/com/ekl/common/acl/dao/NoReaderDao.java)
- 역할: The owner of no-reader alerts (iam.no_reader_alerts).
- 주입받는 것: `JdbcClient`
- 소유 표: iam.no_reader_alerts
- Base: BaseDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `tryDailyLock(UUID)` | boolean | Single daily run per organization: transaction-scoped try lock. | - |
| `openAlert(UUID, UUID)` | boolean | - | - |
| `open(UUID, UUID, String, UUID)` | void | - | - |
| `restore(UUID)` | void | - | - |
| `openAlerts(UUID)` | List<NoReaderRow> | - | - |
| `lock(UUID, UUID)` | Optional<NoReaderRow> | - | - |
| `resolve(UUID, String, UUID, String)` | void | - | - |

### NoReaderQueryDao / NoReaderQueryDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/acl/dao/NoReaderQueryDao.java`](../../core/src/main/java/com/ekl/common/acl/dao/NoReaderQueryDao.java)
- 역할: Reads of the no-reader check: organizations, documents in force and who could read them.
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `organizations()` | List<UUID> | - | - |
| `documents(UUID)` | List<UUID> | Documents still in force (not disposed, not deliberately blocked). | - |
| `classification(UUID, UUID)` | Optional<Integer> | - | - |
| `candidateReaders(UUID, int)` | List<SessionContext> | Active account·employment·assignment triples that hold READ through a role and enough clearance. | - |
| `disposed(UUID)` | boolean | - | - |
| `title(UUID)` | Optional<String> | - | - |

### PolicyChangeDao / PolicyChangeDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/acl/dao/PolicyChangeDao.java`](../../core/src/main/java/com/ekl/common/acl/dao/PolicyChangeDao.java)
- 역할: The owner of policy change requests and their approvals (iam.policy_change_requests).
- 주입받는 것: `JdbcClient`, `JsonMapper`
- 소유 표: iam.policy_change_requests
- Base: BaseDao
- [고유 SQL]: 1곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `propose(SessionContext, PolicyChangeResource, String, String, String, String)` | UUID | - | - |
| `pending(UUID)` | List<PolicyChange.Pending> | - | - |
| `lockProposal(UUID, UUID)` | Optional<PolicyChangeProposal> | - | - |
| `proposalSummary(UUID, UUID)` | Optional<PolicyChange.Pending> | - | - |
| `decide(SessionContext, PolicyChangeProposal, String, String)` | void | - | - |

### PolicyChangeQueryDao / PolicyChangeQueryDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/acl/dao/PolicyChangeQueryDao.java`](../../core/src/main/java/com/ekl/common/acl/dao/PolicyChangeQueryDao.java)
- 역할: Reads of a policy change: the resource tree, folders, principals and ACL rules.
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `find(UUID, UUID)` | Optional<PolicyChangeResource> | - | - |
| `descendants(UUID, UUID)` | List<PolicyChangeResource> | - | - |
| `folders(UUID, UUID)` | List<PolicyChange.Folder> | - | - |
| `principals(UUID)` | List<PolicyChange.Principal> | - | - |
| `principalExists(UUID, UUID)` | boolean | - | - |
| `rules(UUID)` | List<PolicyChange.Rule> | - | - |
| `ancestorDenials(UUID, UUID)` | Set<PolicyChange.Rule> | - | - |
| `denyEnabled(UUID)` | boolean | - | - |
| `emergencyRule(UUID)` | boolean | - | - |
| `sameScope(PolicyChangeResource, PolicyChangeResource)` | boolean | - | - |
| `person(UUID, UUID)` | Optional<UUID> | - | - |
| `overrideReason(UUID)` | String | - | - |
| `authorIsPerson(UUID, UUID)` | boolean | - | - |

### PolicyGraphDao / PolicyGraphDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/acl/dao/PolicyGraphDao.java`](../../core/src/main/java/com/ekl/common/acl/dao/PolicyGraphDao.java)
- 역할: Owns the resource dependency ledger (iam.resource_dependencies) and keeps the search lookup tables iam.resource_policy_paths and iam.resource_dependency_closure in step with the policy parent links and the resource dependencies.
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: 없음
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `refreshPaths(Collection<UUID>)` | void | Rewrites the ancestor rows of the given resources and of every resource below them. | - |
| `refreshDependencies(Collection<UUID>)` | void | Rewrites the source rows of the given resources and of every resource that depends on them. | - |
| `driftedPaths(int)` | List<UUID> | Resources whose ancestor rows differ from what the ledger gives now (at most limit). | - |
| `driftedDependencies(int)` | List<UUID> | Resources whose source rows differ from what the ledger gives now (at most limit). | - |
| `addDependency(UUID, UUID)` | void | resource needs READ on dependsOn (a knowledge version and its source). | - |
| `copyDependencies(UUID, UUID)` | void | A new revision depends on what the revision it was made from depends on. | - |
| `dropUnusedDocumentDependency(UUID, UUID)` | void | Drops the version's dependency on the document when none of its sources is from that document any more. | - |

### PolicyRegistrationDao / PolicyRegistrationDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/acl/dao/PolicyRegistrationDao.java`](../../core/src/main/java/com/ekl/common/acl/dao/PolicyRegistrationDao.java)
- 역할: Reads of policy registration: departments, templates and their rules, the parent folder's policy.
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `activeDepartment(UUID, UUID)` | boolean | - | - |
| `denyEnabled(UUID)` | boolean | - | - |
| `departmentPrincipal(UUID, UUID)` | Optional<UUID> | - | - |
| `template(ResourcePolicyRegistration)` | Optional<PolicyRegistrationTemplate> | - | - |
| `rules(ResourcePolicyRegistration, UUID)` | List<PolicyRegistrationRule> | - | - |
| `inheritedPolicy(ResourcePolicyRegistration)` | Optional<FolderPolicy> | - | - |
| `currentRules(UUID)` | List<PolicyRegistrationRule> | - | - |

## 작업자

### NoReaderScheduler

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/common/acl/NoReaderScheduler.java`](../../core/src/main/java/com/ekl/common/acl/NoReaderScheduler.java)
- 역할: Daily check for resources nobody can read after leaves and transfers (design 3.15.2), one transaction per organization.
- 주입받는 것: `NoReaderService`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `name()` | String | - | - |
| `run()` | int | - | - |
| `daily()` | void | - | - |

### PolicyGraphCheckScheduler

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/common/acl/PolicyGraphCheckScheduler.java`](../../core/src/main/java/com/ekl/common/acl/PolicyGraphCheckScheduler.java)
- 역할: Daily comparison of the search lookup tables with the ledger (design 6.5.2).
- 주입받는 것: `PolicyGraphCheckService`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `name()` | String | - | - |
| `run()` | int | - | - |
| `daily()` | void | - | - |

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| AccessDecision | record |  |
| AclPolicy | record |  |
| AclResource | record | A policy the department owns. |
| AclRuleSet | record | A set of ACL rules, stored once per organization and canonical content (rows of iam.aces). |
| AuthorizationAce | record |  |
| AuthorizationDependency | record | One unreleased dependency of a resource: the source, the action needed on it, and whether the search lookup row (resource_dependency_closure) for it exists. |
| AuthorizationDimensionValue | record |  |
| AuthorizationPolicy | record |  |
| AuthorizationRule | record |  |
| AuthorizationSubject | record |  |
| ClearanceDirectory | interface | Security clearance levels (implemented by the organization directory query DAO). |
| DocumentPlacement | interface | Moves a document into another folder, for a permission change (implemented by the document DAO). |
| EmergencyAccessEntry | record |  |
| EmergencyAccessGrant | record | An emergency access grant; who may see it is decided by the requester and approver rules, not by READ. |
| EmergencyAccessGrantDetail | record |  |
| EmergencyAccessTarget | record |  |
| FolderPlacement | interface | Moves a folder under another parent, for a permission change (implemented by the folder DAO). |
| FolderPolicy | record |  |
| NoReaderAlert | record | An open or resolved alert that a resource in force has no reader. |
| NoReaderRow | record |  |
| PolicyChangeProposal | record |  |
| PolicyChangeRequest | record | A requested policy change waiting for approval, applied or rejected. |
| PolicyChangeResource | record |  |
| PolicyGraphDrift | record | Rows rewritten because they differed from the ledger. |
| PolicyRegistrationRule | record |  |
| PolicyRegistrationTemplate | record |  |
| PrincipalDirectory | interface | The permission principal of a user (implemented by the organization directory DAO). |
| ReadFilter | record | One action (READ for lists, or another action such as DOCUMENT_MANAGE) as SQL, computed by Core once per request from the subject's principals and the ACEs that name them (the READ form of SearchFilter, ADR15): ACLs with a normal READ ALLOW and no READ DENY, READ DENYs for the ancestor path, per-action source grants and denials, clearance and scope values. |
| RegistrationPolicyPreview | record |  |
| ResourcePolicyRegistration | record | A request to create or recalculate a resource policy from its department template. |
| ResourceReadScope | record | A resource and policy revision already allowed for READ by the Core permission layer. |
| ResourceSearchScope | record | A current resource policy already granted SEARCH by the Core permission layer. |
| SearchFilter | record | The values search compares resource policies with, computed by Core once per request from the subject's principals and the ACEs that name them (ADR15, design 6.5.2). |
| TemplatePolicy | record |  |
