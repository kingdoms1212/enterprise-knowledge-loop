# common-group 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph BLO["BLO"]
    n0["GroupBlo"]
  end
  subgraph DAO["DAO"]
    n1["GroupDao"]
  end
  n0 --> n1
```

## 한눈에

| 계층 | 수 |
|---|---|
| BLO | 1 |
| DAO | 1 |

## BLO

### GroupBlo / GroupBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/group/blo/GroupBlo.java`](../../core/src/main/java/com/ekl/common/group/blo/GroupBlo.java)
- 주입받는 것: `GroupDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `findActiveGroups(UUID, UUID)` | List<GroupSummary> | - | - |

## DAO

### GroupDao / GroupDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/group/dao/GroupDao.java`](../../core/src/main/java/com/ekl/common/group/dao/GroupDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `findActiveGroups(UUID, UUID)` | List<GroupSummary> | - | - |

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| GroupSummary | record |  |
