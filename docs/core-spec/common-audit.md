# common-audit 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph BLO["BLO"]
    n0["AuditBlo"]
  end
  subgraph DAO["DAO"]
    n1["AuditDao"]
  end
  n0 --> n1
```

## 한눈에

| 계층 | 수 |
|---|---|
| BLO | 1 |
| DAO | 1 |

## BLO

### AuditBlo / AuditBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/audit/blo/AuditBlo.java`](../../core/src/main/java/com/ekl/common/audit/blo/AuditBlo.java)
- 주입받는 것: `AuditDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `recordAccess(ResourceAccessAudit)` | void | - | - |
| `recordRead(SessionContext, UUID, String, ReadDecision, boolean)` | void | A read through the base template: READ, or EMERGENCY_READ when an emergency grant allowed it. | - |

## DAO

### AuditDao / AuditDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/audit/dao/AuditDao.java`](../../core/src/main/java/com/ekl/common/audit/dao/AuditDao.java)
- 역할: The owner of audit.audit_events: every audit row is added here, none is changed.
- 주입받는 것: `JdbcClient`
- 소유 표: audit.audit_events
- Base: AppendOnlyDao
- [고유 SQL]: 1곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `recordAccess(ResourceAccessAudit)` | void | - | - |
| `record(AuditEvent)` | void | after_meta is built in SQL so each value keeps its database type in the JSON (a timestamptz stays in the database's format), as the business DAOs wrote it before the audit insert moved here. | - |

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| AuditEvent | record | One audit event as audit.audit_events stores it. |
| AuditEventSummary | record |  |
| ResourceAccessAudit | record |  |
