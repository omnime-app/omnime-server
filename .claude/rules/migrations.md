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
- 임베딩/벡터 테이블은 `schedules`와 분리한다. 재임베딩이 일정 애그리게이트를 건드리면 안 된다.
