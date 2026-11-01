# 운영 사본 연습 (재설계 검증 L6, 초안)

모임·근무표·일정 재설계를 운영에 올리기 전에, 운영 DB 사본으로 마이그레이션 전체를 돌려 수 대조·점검 조회문 0줄을 확인하는 절차다.
**통합 가지에 PR A~E가 다 들어온 뒤에 한다.** 지금(PR-0)은 스크립트 틀이고, 이번 PR에서 운영에 돌리지 않았다
(고정 데이터를 넣은 로컬 DB를 운영 대신 두고 ①~⑤를 끝까지 돌려 확인했다).

## 지키는 것

- **운영 접속 정보는 어느 파일에도 없다.** ①은 사용자의 터미널에서 사용자가 돌린다. 접속은 그 셸의 libpq 환경
  (`PGSERVICE` 또는 `PGHOST`·`PGPORT`·`PGDATABASE`·`PGUSER`)으로, 비밀번호는 `PGPASSFILE` 또는 pg_dump의 입력 프롬프트로만 준다.
  `PGPASSWORD`가 있으면 멈춘다(셸 기록·대화에 남는다). 스크립트는 운영 주소를 출력하지 않는다.
- **덤프는 실제 회원 데이터다.** 저장소 밖 `~/omnime-rehearsal/`(권한 700, 파일 600)에만 두고 끝나면 지운다.
- **사본은 이 기계에서만 열린다.** 로컬 Docker Postgres를 `127.0.0.1`에만 묶는다(비밀번호 없는 trust 인증, 밖에서 닿지 않는 일회용).
- **운영 열쇠를 쓰지 않는다.** ③이 잠근 칸을 시험 열쇠로 잠근 가짜 값으로 덮는다(원래 값을 풀지 않는다). 로컬 주소가 아니면 멈춘다.
- **사본에만 쓴다.** ②가 사본 DB에 표식(`COMMENT ON DATABASE … IS 'omnime-rehearsal'`)을 남기고, ③은 docker로 그 컨테이너의 포트·표식을 먼저 본 뒤
  스크러버가 붙은 DB의 표식을 쓰기 전에 다시 본다 — 같은 포트에 운영으로 가는 터널이 열려 있어도 그 DB에는 표식이 없어 멈춘다.
- **평문 개인정보도 가짜로.** ③은 글을 담을 수 있는 칸(text·varchar·char·json·jsonb·bytea·글 배열·vector) 전부를 분류표와 맞추고, 분류 안 된 칸이
  하나라도 있으면 아무것도 바꾸지 않고 멈춘다(fail-closed). 덮기(닉네임 → `회원 N`, 연동 계정·방 이름·방 id·캘린더 이름·근무 이름·종류 이름·거래 id 등 —
  같은 원래 값은 어느 표에서든 같은 가짜 값), 줄 지우기(대화·받은 메시지·문의·신고 글·탈퇴 의견·운영자·운영 기록·분석 이벤트·로그인 계정·푸시 토큰),
  구조 값(상태·코드·enum·근무 id·시간대·운영자가 쓴 공개물 — 칸마다 까닭)이다.
- 이 연습이 만든 컨테이너(`omnime-rehearsal-pg`)만 지운다. Docker Desktop과 다른 컨테이너는 건드리지 않는다.

## 순서

```bash
# ① 덤프(사용자 터미널). 운영에 붙는 터널·프록시는 평소처럼 먼저 연다.
export PGSERVICE=<~/.pg_service.conf의 이름>    # 또는 PGHOST·PGPORT·PGDATABASE·PGUSER를 이 셸에서만
export PGPASSFILE=~/.pgpass                     # 선택(없으면 프롬프트). 줄의 host 칸은 *로 둔다 — 아래 참고
scripts/prod-rehearsal/01-dump.sh               # → ~/omnime-rehearsal/prod-<시각>.dump

# ② 복원(로컬 Docker, 127.0.0.1:55433)
scripts/prod-rehearsal/02-restore.sh ~/omnime-rehearsal/prod-<시각>.dump

# ③ 개인정보를 가짜 값으로(잠근 칸은 시험 열쇠, 평문은 뜻이 남는 가짜 값, 남이 쓴 글이 든 표는 줄째 지움)
scripts/prod-rehearsal/03-scrub.sh

# ④ 옮기기 전: 점검(0이어야 함 — 아니면 1로 끝난다)·갈래별 수 → ~/omnime-rehearsal/check-before-<시각>.txt
scripts/prod-rehearsal/04-check.sh before

# ⑤ 마이그레이션 전체(통합 가지의 서버를 이 사본으로 한 번 띄우면 Flyway가 올린다 — 나중 PR이 명령을 채운다)
#    SPRING_DATASOURCE_URL=jdbc:postgresql://127.0.0.1:55433/omnime ... ./gradlew :app:api:bootRun (시험 열쇠로)

# ⑥ 옮긴 뒤: 같은 점검·수 → before 파일과 견준다. 어긋나면 고치고 ②부터 다시.
scripts/prod-rehearsal/04-check.sh after

# ⑦ 치우기 — 컨테이너만 지운다. 덤프·결과는 확인이 끝나면 직접: rm -rf ~/omnime-rehearsal
scripts/prod-rehearsal/05-teardown.sh
```

- pg_dump는 이 기계의 것(17 이상)을 쓰고, 없으면 운영과 같은 이미지(`pgvector/pgvector:pg17`) 안의 것을 쓴다. 그때 `localhost`는
  컨테이너 안에서 이 기계가 아니라 `host.docker.internal`로 바꿔 붙는다 — `~/.pgpass`의 host 칸이 `localhost`면 맞지 않으니 `*`로 둔다.
- ④의 점검은 시험(`ProdShapeWorldTest`)과 같은 파일(`infrastructure/persistence/src/testFixtures/resources/prod-shape/invariants.sql`)을
  돈다. 옮기기 전에 0이 아닌 점검이 있으면(예: `roster_shift_and_position_ids_known`) 그 갈래의 마이그레이션이 멈출 데이터라 먼저 정리한다.
- 수 세기는 `counts.sql`이다. 지금은 옮기기 "전" 수만 있고, 재설계 PR이 갈래마다 "옮긴 뒤" 줄을 채운다.
- ③ 뒤에도 사본은 밖으로 내보내지 않는다 — 일정 시각·사람 사이의 관계(누가 어느 모임에 있나)는 그대로 남는다.
- 응답 대조(L4)를 사본 회원 전체로 하는 것과 실측(설계 10절 EXPLAIN)은 통합 뒤 이 사본 위에서 한다(나중 PR이 명령을 더한다).
