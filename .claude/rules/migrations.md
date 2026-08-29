---
paths:
  - "infrastructure/persistence/src/main/resources/db/migration/*.sql"
  - "app/api/src/main/resources/config/application-jpa.yml"
---

# 스키마 변경

Flyway가 스키마를 소유하고 `ddl-auto`는 `validate`다. Hibernate가 테이블을 만들게 하지 않는다.

- 변경은 `V<n>__<snake_case>.sql` 파일 **추가**로만 한다.
- **이미 적용된 마이그레이션을 수정하지 않는다.** 되돌릴 일이 생기면 다음 버전을 올린다.
- 마이그레이션은 그것을 필요로 하는 코드와 같은 커밋에 넣는다.
- **worktree에서 작업할 때 공유 로컬 DB에 마이그레이션을 적용하지 않는다.** 자기 브랜치에만 있는
  마이그레이션을 공유 DB에 적용하면, 병합 후 다른 브랜치의 더 낮은 버전이 "적용 안 된 과거 버전"이
  되어 Flyway 검증이 실패한다. 확인이 필요하면 일회용 컨테이너를 띄운다.
- 임베딩/벡터 테이블은 `schedules`와 분리한다. 재임베딩이 일정 애그리게이트를 건드리면 안 된다.
