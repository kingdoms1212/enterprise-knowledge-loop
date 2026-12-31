# core-demo 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph worker["작업자"]
    n0["DemoSampleController"]
    n1["DemoSeedRunner"]
  end
  subgraph other["다른 영역"]
    n2["IssueIntakeService"]
  end
  n0 --> n2
```

## 한눈에

| 계층 | 수 |
|---|---|
| 작업자 | 2 |

## 작업자

### DemoSampleController

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/core/demo/DemoSampleController.java`](../../core/src/main/java/com/ekl/core/demo/DemoSampleController.java)
- 역할: "[샘플 VOC 3건 생성]" for the development demo (design 8.5.1).
- 주입받는 것: `IssueIntakeService`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `create(HttpServletRequest, Authentication, String)` | Map<String, Object> | - | Conflict 409, Forbidden 403, Unavailable 503, Unprocessable 422 |

### DemoSeedRunner

- 계층: 작업자
- 원본: [`core/src/main/java/com/ekl/core/demo/DemoSeedRunner.java`](../../core/src/main/java/com/ekl/core/demo/DemoSeedRunner.java)
- 역할: Development-only demo organization (design 1.9.1, "개발 환경 전용 데모 데이터 초기화").
- 주입받는 것: `JdbcClient`, `DataSource`, `PlatformTransactionManager`, `PasswordEncoder`, `String`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `run(ApplicationArguments)` | void | - | - |
