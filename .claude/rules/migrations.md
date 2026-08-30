---
paths:
  - "infrastructure/persistence/src/main/resources/db/migration/**/*.sql"
  - "app/api/src/main/resources/config/application-datasource.yml"
  - "app/api/src/main/resources/config/application-jpa.yml"
---

# 스키마 변경

Flyway가 스키마를 소유하고 `ddl-auto`는 `validate`다. Hibernate가 테이블을 만들게 하지 않는다.

## 폴더와 이름

폴더는 둘이다. `db/migration/legacy/`(V1~V38)는 **봉인**이고 `db/migration/2026/`에만 추가한다.

- **`legacy/`는 열지 않는다.** 이름을 바꾸거나 파일을 옮기면 `flyway_schema_history`에 적힌 스크립트
  이름과 어긋나 이미 적용된 DB가 기동에서 죽는다. 새 파일도 여기 넣지 않는다.
- 새 파일 이름은 `V<YYYYMMDD>_<HHMM>__<snake_case>.sql`.
  예: `V20260830_2317__schedule_recurrence.sql` → Flyway 버전 `20260830.2317` (`_`가 소수점이다).
  접두사는 `date +V%Y%m%d_%H%M`로 만든다.
- **순번(`V39`)을 쓰지 않는다.** 열린 PR끼리 번호가 겹쳐 병합 순서에 따라 기동이 깨지는 일이 두 번
  있었다(V27 체크섬, V34 순서). 타임스탬프는 겹치지 않고 항상 `38`보다 크다.
- `out-of-order: true`가 짝이다. 그래야 늦게 병합된 낮은 타임스탬프도 "적용 안 된 과거 버전"이
  되지 않는다.
- `scripts/check-migrations.sh`가 폴더와 이름을 검사한다.

## location은 하위 폴더를 각각 적는다

`classpath:db/migration/legacy,classpath:db/migration/2026`. `classpath:db/migration` 하나로 묶으면
Flyway가 기록하는 스크립트 이름이 `legacy/V1__init.sql`로 바뀌어 기존 이력과 어긋난다. 값은
`application-datasource.yml`과 테스트의 `MigrationLocations` 두 곳에 있고 서로 같아야 한다.

## 그 밖에

- **이미 적용된 마이그레이션을 수정하지 않는다.** 되돌릴 일이 생기면 다음 버전을 올린다.
- 마이그레이션은 그것을 필요로 하는 코드와 같은 커밋에 넣는다.
- **worktree에서 작업할 때 공유 로컬 DB에 마이그레이션을 적용하지 않는다.** 자기 브랜치에만 있는
  마이그레이션을 공유 DB에 적용하면, 병합 후 다른 브랜치의 더 낮은 버전이 "적용 안 된 과거 버전"이
  되어 Flyway 검증이 실패한다. 확인이 필요하면 일회용 컨테이너를 띄운다.
- 임베딩/벡터 테이블은 `schedules`와 분리한다. 재임베딩이 일정 애그리게이트를 건드리면 안 된다.
