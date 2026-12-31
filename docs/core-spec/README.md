# Core 클래스 명세서

영역(업무 패키지)마다 한 장이다. 각 장은 흐름 그림, 계층별 클래스(역할·주입받는 인터페이스·공개 메서드 표), 모델 목록으로 되어 있다. 구조 규칙과 그 이유는 [Core 설계 문서](../core-architecture.md)에 있다.

## 읽는 법

- 한 항목은 인터페이스와 그 구현(`XxxImpl`)을 한 묶음으로 보인다. 구현이 따로 없는 빈(작업자·예약 작업)은 클래스 하나로 보인다.
- 트랜잭션: Service 메서드에 걸린 `@Transactional`(메서드에 없으면 클래스에 걸린 것). Service가 아닌 계층은 트랜잭션을 열지 않는다(구조 시험 `transaction`).
- 업무 예외: 그 메서드(같은 클래스 private 메서드 포함)가 직접 만드는 `framework/exception` 예외와, 주입받은 BLO·DAO 메서드를 불러 올라오는 예외를 합친 것이다(이름과 HTTP 상태). 원본 글자를 읽어 모은 것이라 실제로 그 길을 타지 않는 예외가 들어 있을 수 있다.
- DAO의 소유 표: 그 DAO가 `Table.of(...)`로 맡은 표다. 표 하나는 쓰기 DAO 하나만 맡는다.
- [고유 SQL]: Base가 만드는 기본 SQL로 안 되는 곳(insert-select, update-from 등)에 붙인 표시의 수다.

다시 만들기:

```powershell
python core/scripts/core_spec.py
```

## 영역

| 영역 | 패키지 | Controller | Service | BLO | DAO | 작업자 | 모델 |
|---|---|---|---|---|---|---|---|
| [common-acl](common-acl.md) | `com.ekl.common.acl` | 3 | 4 | 8 | 11 | 2 | 34 |
| [common-audit](common-audit.md) | `com.ekl.common.audit` | 0 | 0 | 1 | 1 | 0 | 3 |
| [common-auth](common-auth.md) | `com.ekl.common.auth` | 1 | 1 | 2 | 3 | 1 | 4 |
| [common-document](common-document.md) | `com.ekl.common.document` | 1 | 1 | 2 | 2 | 0 | 6 |
| [common-folder](common-folder.md) | `com.ekl.common.folder` | 1 | 1 | 2 | 1 | 0 | 2 |
| [common-group](common-group.md) | `com.ekl.common.group` | 0 | 0 | 1 | 1 | 0 | 1 |
| [common-organization](common-organization.md) | `com.ekl.common.organization` | 1 | 1 | 1 | 3 | 0 | 3 |
| [common-support](common-support.md) | `com.ekl.common.support` | 0 | 0 | 2 | 2 | 1 | 6 |
| [common-user](common-user.md) | `com.ekl.common.user` | 0 | 0 | 1 | 1 | 0 | 1 |
| [core-ai](core-ai.md) | `com.ekl.core.ai` | 0 | 0 | 0 | 0 | 1 | 7 |
| [core-assistant](core-assistant.md) | `com.ekl.core.assistant` | 1 | 1 | 3 | 1 | 0 | 9 |
| [core-demo](core-demo.md) | `com.ekl.core.demo` | 0 | 0 | 0 | 0 | 2 | 0 |
| [core-distribution](core-distribution.md) | `com.ekl.core.distribution` | 2 | 3 | 4 | 2 | 1 | 8 |
| [core-document](core-document.md) | `com.ekl.core.document` | 3 | 3 | 2 | 2 | 0 | 5 |
| [core-feedback](core-feedback.md) | `com.ekl.core.feedback` | 1 | 1 | 1 | 1 | 0 | 2 |
| [core-issue](core-issue.md) | `com.ekl.core.issue` | 4 | 5 | 6 | 5 | 1 | 22 |
| [core-job](core-job.md) | `com.ekl.core.job` | 1 | 6 | 8 | 5 | 7 | 4 |
| [core-knowledge](core-knowledge.md) | `com.ekl.core.knowledge` | 6 | 6 | 8 | 7 | 2 | 14 |
| [core-retrieval](core-retrieval.md) | `com.ekl.core.retrieval` | 4 | 4 | 12 | 7 | 2 | 7 |
