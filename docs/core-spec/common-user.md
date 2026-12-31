# common-user 영역 클래스 명세

> 이 문서는 `core/scripts/core_spec.py`가 원본에서 만든다. 손으로 고치지 말고 원본을 고친 뒤 다시 만든다.

## 흐름

화살표는 생성자로 주입받는 방향(부르는 쪽 → 불리는 쪽)이다.

```mermaid
flowchart LR
  subgraph BLO["BLO"]
    n0["UserBlo"]
  end
  subgraph DAO["DAO"]
    n1["UserDao"]
  end
  n0 --> n1
```

## 한눈에

| 계층 | 수 |
|---|---|
| BLO | 1 |
| DAO | 1 |

## BLO

### UserBlo / UserBloImpl

- 계층: BLO
- 원본: [`core/src/main/java/com/ekl/common/user/blo/UserBlo.java`](../../core/src/main/java/com/ekl/common/user/blo/UserBlo.java)
- 주입받는 것: `UserDao`

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `findActiveUser(UUID, UUID)` | Optional<ActiveUser> | - | - |

## DAO

### UserDao / UserDaoImpl

- 계층: DAO
- 원본: [`core/src/main/java/com/ekl/common/user/dao/UserDao.java`](../../core/src/main/java/com/ekl/common/user/dao/UserDao.java)
- 주입받는 것: `JdbcClient`
- 소유 표: 없음(조회 전용)
- Base: QueryDao
- [고유 SQL]: 0곳

| 메서드 | 돌려주는 것 | 설명 | 업무 예외 |
|---|---|---|---|
| `findActiveUser(UUID, UUID)` | Optional<ActiveUser> | - | - |

## 모델(계층 사이를 오가는 데이터)

| 이름 | 종류 | 설명 |
|---|---|---|
| ActiveUser | record |  |
