# 재설계 검증 틀 (모임·근무표·일정, PR-0)

통합 가지 `redesign/team-roster-schedule`로 들어가는 PR A~E가 운영 데이터를 안전하게 옮겼는지 증명하는 바탕이다.
설계의 검증 겹(L1~L7) 중 이 틀이 주는 것은 L1·L2·L4의 도구와 L6의 스크립트 초안이다.

| 겹 | 자리 | 무엇 |
|---|---|---|
| 고정 데이터 | `infrastructure/persistence/src/testFixtures/resources/prod-shape/world.sql` + `ProdShapeWorld` | 운영에 있을 수 있는 모양을 일부러 다 담은 작은 세계(사람 8, 일정 44, 모임 5 + 완전 삭제 1, 근무표 3) |
| L1 | `ProdShapeWorldTest` | 빈 DB를 `ProdShapeWorld.SCHEMA_VERSION`까지 올리고 → 고정 데이터 → 나머지 마이그레이션. 경우마다 한 줄 이상 있는지 |
| L2 | `prod-shape/invariants.sql` + `ProdShapeChecks` | 점검 조회문. 고정 데이터에서 0줄, 점검마다 깨 보면 잡히는지(또는 DB가 거절하는지) |
| L4 | `app/api/.../golden/` | 회원 8명 × 앱 GET 191개 + Omni 읽기 도구 51개를 JSON으로 뽑고 비교 |
| L6 | `scripts/prod-rehearsal/` | 운영 사본 연습(덤프 → 복원 → 가짜 값 → 점검·수 세기) |

## 재설계 PR이 할 일

- **L1**: 마이그레이션 시험은 `ProdShapeWorldTest`의 순서(기준 버전까지 → `ProdShapeWorld.load` → 나머지)를 그대로 쓰고,
  옮기기 전후 값을 줄 단위로 단언한다. `world.sql`은 고치지 않는다 — 운영의 지금 모양이라 재설계가 진행돼도 그대로다.
  빠진 운영 모양을 찾았으면 `world.sql`에 더하고 `ProdShapeWorldTest.CASES`에 이름을 더한다(기준선을 다시 뽑는다).
- **L2**: 새 표를 만들면 `invariants.sql`의 해당 점검을 새 표 판으로 바꿔 끼운다(이름은 그대로, `why`에 무엇이 바뀌었는지).
  점검을 더하면 `ProdShapeWorldTest.BREAKERS`에 깨는 문장을 함께 더한다 — 없으면 시험이 실패한다.
- **L4**: 아래 절차로 기준선과 결과를 견주고, 보고(`compare-report.txt`)를 PR 본문에 요약한다. 설계 8절의 두 동작 말고 차이 0.
- **L6**: 자기 갈래의 "옮긴 뒤" 수 세기를 `scripts/prod-rehearsal/counts.sql`에 더한다.

## L4 응답 대조 절차

기준선은 **PR을 머지하기 직전의 통합 가지**(= 옮기기 전 서버)로, 결과는 **PR 가지**로 뽑는다. 둘을 이어서(같은 날, 한 시간 안에) 뽑는다 —
"지난날"·"이미 시작한 근무"·한국어 날짜가 지금 시각을 보기 때문이다. 비교기는 기준일이 다르거나 한 시간 넘게 떨어지면 보고에 적는다.

```bash
git worktree add ../golden-base origin/redesign/team-roster-schedule
(cd ../golden-base && ./gradlew :app:api:goldenCapture -Pgolden.out=$HOME/golden/base -Pgolden.label=base)
./gradlew :app:api:goldenCapture -Pgolden.out=$HOME/golden/pr -Pgolden.label=pr-A        # PR 가지에서
./gradlew :app:api:goldenCompare -Pgolden.baseline=$HOME/golden/base -Pgolden.result=$HOME/golden/pr
git worktree remove ../golden-base
```

- 뽑기는 일회용 DB(Testcontainers)에 고정 데이터를 넣고 서버를 띄운다. 바깥 AI(모델·판정·임베딩)는 부르면 멈추는 대역이고,
  Omni 도구는 모델 없이 도구 관문으로 바로 부른다. 워커는 꺼져 있다. 고정 데이터로 500이 나면 뽑기가 실패한다.
- 폴더는 비어 있어야 한다. 결과는 `meta.json` · `http/<회원>/<이름>.json` · `omni/<회원>/<이름>.json`.
- 비교기는 차이가 있으면 1로 끝난다(Gradle은 실패로 보인다). 보고는 결과 폴더의 `compare-report.txt`.
- 읽을 끝점·도구를 더하면 `GoldenReads` 한 곳에 더한다. 기준선도 같은 목록으로 다시 뽑는다(기준선에만·결과에만 파일로 드러난다).

## 정규화 규칙 (`GoldenNormalizer`와 같은 차례)

1. **칸 차례**: 객체의 칸은 이름 차례로 본다. 배열 차례는 그대로 본다 — 정렬도 응답 계약이다.
2. **뽑는 동안의 시각**: 뽑기 시작~끝(앞뒤 10분) 안의 순간은 `<now>`(오류 본문의 `timestamp` 등).
3. **날짜·순간**: `2026-11-04` → 기준일에서 센 `D+3`. 오프셋 있는 순간은 서울 시각으로 `D+3 09:00:00`(초 밑이 있으면 함께),
   오프셋 없는 벽시계 시각(Omni의 `2026-11-02T20:00`)은 `D+1 20:00`. 글 안의 것도 바꾼다. 한국어 날짜("11월 4일")는 그대로.
4. **id**: 고정 데이터 id(가운데 `-0000-4000-8000-`)는 그대로, 서버가 새로 만든 id는 파일 안 처음 나온 차례로 `<id#n>`.
5. **흔들리는 칸**: `GoldenNormalizer.VOLATILE_KEYS`의 칸은 `<volatile>`. 지금은 비어 있다 — 같은 고정 데이터로 두 번 뽑아
   비교했을 때(재현성) 규칙 1~3만으로 차이가 0이었다. 칸을 더할 때는 재현성 차이로 근거를 댄다.
6. 글이 통째로 JSON이면(Omni 결과) 풀어서 1~5를 적용한다.

규칙을 넓히면 진짜 차이를 덮는다. 고치면 `GoldenNormalizerTest`와 이 절을 함께 고친다.
