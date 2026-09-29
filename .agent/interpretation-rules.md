# Interpretation Rules

AI 해석과 제안에 대한 규칙. 확정 일정·카테고리는 [domain-rules.md](domain-rules.md)에 있다.
변경·취소의 대상 찾기는 [target-resolution.md](target-resolution.md), 잡의 시간 제한·실패 알림·재시도는
[interpretation-jobs.md](interpretation-jobs.md)에 있다.

## AI 폴백 정책

`FallbackAiGateway`는 주 제공자(OpenRouter)가 **어떤 이유로든** 실패하면 보조(OpenAI)로 넘긴다. 예전에는
재시도 가능한 실패만 넘겼는데, 크레딧 부족 402가 보조를 둔 채 잡을 죽였다. 넘길 때 사유를 warn으로 남긴다.
`fallbackEnabled`가 꺼져 있으면 넘기지 않는다.

제공자마다 시간 제한이 있다(연결 5초, 읽기 20초, `ai.<provider>.*-timeout`). 주·보조가 차례로 다 기다려도
잡 실행 제한(60초) 안에 끝나게 잡은 값이다. 시간 초과는 연결 실패와 같이 `RetryableAiException`이 된다 —
그래서 JDK HTTP 클라이언트를 쓴다(`SimpleClientHttpRequestFactory`는 시간 초과를 응답 읽기 실패로 올린다).

지시문마다 모델 목록을 둔다(`ai.tasks.<task>.models`, `AiRequest.task`). 둘 이상이면 OpenRouter `models`로 보내 앞 모델이
실패하면 넘어가고, 답이 JSON이 아니면 클라이언트가 다음 모델로 한 번 더 부른다(사용량은 합친다).

## AI 사용량 장부

모델을 부를 때마다 `ai_usage_records`에 한 줄(사람·지시문 판·실제 모델·토큰·비용). `RecordingAiGateway`는
**캐시 안쪽**에 둔다 — 캐시 적중은 돈이 들지 않았다. 새 호출 자리는 `AiRequest`에 `AiCaller`를 싣는다.
**한 달 AI 비용 예산**(`plans.*.monthly-ai-budget-krw`)은 **메신저 자동 분석만** 거른다. 사용자가 보낸 요청은 횟수만
본다(횟수가 남으면 언제나 쓴다). 메신저 잡은 횟수 한도와 같은 잠금 안에서 "이번 달 쓴 비용 + 대기 잡마다 최악 비용
+ 새 잡의 최악 비용 ≤ 예산"일 때만 저장된다. **지금은 꺼져 있다**(`ai.budget.enforced`) — 비용이 과해지면 켠다.

## 읽는 방식

`ScheduleReader`(`SplitScheduleReader`)가 가르기 → 추가/변경·삭제 지시문으로 읽고, 답을 `{"events":[...]}` 모양으로
옮긴다 — 해석 서비스의 뒤쪽은 이 모양만 안다. 보기 조각은 첫 것만 보기 지시문이 찾기 조건(`view`)으로 옮기고 일정은 서버가 달력
목록과 같은 유스케이스로 찾는다(`AnswerCalendarView`, 맞은 것이 없어도 DONE, 메신저 자동 입력은 부르지 않음). 앞 턴(EARLIER)은 대화 요청의 가르기·변경에만 싣고 번호는 [target-resolution.md](target-resolution.md)대로 푼다. 여정은 종일 여정 + 코스(`courseStops`, 날 없는 곳은 첫 날, 기간 밖 날도 그대로, `max-course-stops`를 넘으면 `courseTruncated`)이고, 여정 종류로 수락하면 한 트랜잭션에 코스로, 아니면(자동 반영 포함) 메모 줄로 간다. 있는 여정의 **코스 고치기**(`EDIT_COURSE`, 모델의 `COURSE`)는 언제나 묻는다 — 여정은 이름·앞 턴 번호로, 이름이 없으면 그 곳을 가진 진행 중·다가올 여정으로 찾고(여럿이면 고르기), 곳은 이름 + 말한 날·시각으로 맞춰 못 맞춘 줄은 `courseEdits.unmatched`(`COURSE_UNMATCHED`)로 남기며, 수락은 그 순간의 코스에 한 트랜잭션으로 반영한다(기간 밖 날 허용).
**일정 분석(`ANALYZE`, `POST /v1/schedules/{id}/analysis`)은 지시문만 따로고 뒤쪽은 해석 그대로다.** 변경·하위 작업은 서버가 정한 대상
(`ScheduleReference.scheduleId`, JSON으로 읽지 않는다)으로 못 박아 찾지 않고, 언제나 묻는다. 편집자도 부르고 수락한다(취소는 소유자만),
같은 일정의 대기·실행 중 분석은 한도 잠금 안에서 409 `ANALYSIS_IN_PROGRESS`.

**메모장 메모를 함께 보내면 먼저 뺀다(claim-first).** 메모 빼기와 잡 저장은 한 트랜잭션이고 하나라도 없으면 409 `MEMO_ALREADY_SENT`,
붙잡혀도(HELD) 메모는 잡에 남는다. 말은 메모가 적은 차례(오래된 것 먼저), 직접 보낸 글이 마지막이고 **말마다 제 기준 시각**
(`m1 written …`/`m2 sent …`)으로 읽는다. 적은 글 + 메모 합계는 요금제 글자 수(402 `INTERPRETATION_TEXT_LIMIT`, 음성 글은 제외).

## 해석 결과 계약

모델은 `{"events":[…],"truncated":bool}`을 돌려주고, **한 입력이 제안 여러 건이 될 수 있다.**
`ScheduleDraft`를 담는 `ScheduleProposal`이 `confidence`와 원문을 갖는다.

- **`confidence`는 제안마다 따로 매긴다.** 여럿 중 둘은 확실하고 셋은 흐릿할 수 있고, 자동화 판정이
  의미를 가지려면 각 건이 따로 판정받아야 한다. 값은 0과 1 사이다.
- 상한은 `interpretation.max-events`(기본 3)다. **상수로 되돌리지 않는다** — 나중에 요금제 경계가
  되므로 배포 없이 움직일 수 있어야 한다. 모델이 상한을 넘겨도 서버가 자르고 `truncated`로 남긴다.
- 같은 입력에서 나온 제안은 nullable `group_id`를 공유한다. 한 건짜리 해석에는 묶음이 없다.
- `startAt`/`endAt`은 아는 경우 ISO-8601 offset date-time이다.
- **응답은 조치마다 다른 칸을 쓴다.** 생성은 `schedule`, 변경은 `reference` + `changes`, 취소는
  `reference`만이다. **셋을 한 평면에 두지 않는 것이 이 계약의 요점이다** — 예전에는 대상 시각과 새
  시각이 같은 층에 있어 대상 시각이 비면 새 시각이 그 자리를 대신했고, 대상 찾기가 *일정이 있을 리
  없는 목적지*를 뒤졌다. 지금은 목적지가 조회에 닿을 경로 자체가 없다.
- **`reference`는 바뀌기 전만 담는다.** `scope`(ONE|ALL) · `query` · `from`/`to` · `location` ·
  `allDay`이고 **필수는 없다.** 입력이 말해 주지 않은 것은 모델도 채우지 못하므로, 조건을 요구하면
  그런 요청이 통째로 죽는다. 성립하지 않는 것은 **범위 없는 `ALL`** 하나뿐이다("내 일정 전부").
- **`ALL`과 `query`는 배타가 아니다.** "내일 회의 전부 취소"는 `ALL`이면서 검색어가 "회의"다.
  임베딩을 탈지는 `scope`가 아니라 **검색어의 유무**가 정하고, `scope`는 고르는 규칙(1위 하나 vs
  통과분 전부)에만 쓴다.
- **`changes`는 반영하는 쪽과 같은 칸만 둔다**: `startAt` · `date` · `dateShiftDays` · `timeOfDay` ·
  `timeShiftMinutes` · `endAt` · `location` · `allDay` · `newTitle` · `category`. 초안의 `title`은 변경·취소에서
  "대상을 가리키던 이름"(`reference.query`)이라 **새 제목은 `newTitle`에 따로** 둔다 — 같은 칸이면 찾는 말이
  제목을 덮는다. `category`는 종류 **이름**이고 서버가 새 일정 종류 추천과 같은 규칙으로 맞춘다(못 맞추면 그
  항목만 빼고 `categoryNotFound`). **분 이동·새 제목·종류 세 칸은 요청의 `acceptsRenames`가 참일 때만** 받는다
  (이름은 옛것, 뜻은 새 칸 전부. 옛 앱은 빼고 남는 것이 없으면 `NOTHING_TO_CHANGE`). "최근 일정"·회차 범위는 가리지 않는다.
  분 이동은 `timeOfDay`와 함께 오면 `timeOfDay`가 이기고, 종일 일정에는 반영하지 않는다(`ALL_DAY_TIME_SHIFT`). 계산은 [domain-rules.md](domain-rules.md).
- **3단계 칸(분 이동·새 제목·종류·"최근 일정")을 쓴 제안은 자동 반영하지 않는다**(2026-09-24 결정). 운영 기록으로
  재기 전까지다. `reference.occurrenceScope`(THIS|ALL)는 카드의 기본 선택이고, 반영 범위는 수락 본문의 `occurrenceScope`가 정한다(없으면 계열 전체, 반복에 날짜를 못 박은 `SERIES_DATE_FIXED`만 이번 회차).
- **시간을 바꾸는 축이 넷인 이유는 사용자가 아는 것이 네 가지이기 때문이다.** 날짜+시각(`startAt`),
  절대 날짜(`date`), 상대 이동(`dateShiftDays`), 시각만(`timeOfDay`). 빈 칸은 "모른다"가 아니라
  **"안 바뀐다"**이고, 그 값을 아는 것은 반영 시점에 읽는 대상 일정이다. 상대 이동은 대상마다 제
  날짜에 더하므로 **여러 건을 함께 옮길 때 유일하게 맞는 칸**이다 — 절대 날짜는 전부를 같은 날로 몬다.
- **제안이 성립하는 조건은 조치마다 다르다.** 생성은 제목 + `startAt`, 변경은 바꿀 것 하나, 취소는
  대상을 가리킬 수 있으면 된다. **변경·취소는 제목을 요구하지 않는다** — "내일 일정 전부 미뤄줘"에는
  댈 이름이 없다. 시각 없는 날짜를 종일로 접는 규칙은 **생성에만** 적용한다.

## 초안과 지시문

- `categoryId`와 미리 알림은 AI가 알 수 없어 초안에 없다. 수락하면서 사용자가 고른다. 자동 확정은 미리 알림을 비우고,
  **새 일정은 AI가 읽은 성격(`kind`)의 종류가 꼭 하나일 때만 그 종류로 넣는다**(`SoleCategoryLookup`). 없거나 여럿이면 자동 모드여도
  `CATEGORY_UNCLEAR`로 묻는다 — 여럿에서 이름·쓰임으로 짐작하지 않는다(2026-09-29). 수락 추천도 하나면 그것(일반 포함)이다.
- **달력에 오르는 것은 회의만이 아니다.** 지시문 첫 줄이 마감·기한·제출을 함께 열거한다. "calendar
  event"라고만 쓰면 모델이 제출 마감을 행정 공지로 읽고 빈 배열을 돌려준다(실제로 났던 버그다).
  시각 없는 날짜는 종일 일정으로 접는다 — 접지 않으면 시각을 지어내거나 그 건을 버린다.
- **없는 사실을 지어내지 않는다.** 모르는 필드는 지시문이 **빼게** 한다(null을 적지 않는다 —
  512토큰 안에 다섯 건이 들어가는 여유가 거기서 나온다). 프롬프트를 고칠 때도 이 조항은 유지한다.
- **반복은 한 건이고 `startAt`은 첫 회차다.** 회차마다 한 건으로 펼치지 않는다. `DraftRecurrence`에
  요일 목록이 없어 "매주 월·수"는 WEEKLY 두 건이다. 지시문이 이 셋을 명시한다 — 빠지면 모델이
  `startAt`을 비워 `NO_SCHEDULE`로 끝난다(실제로 났던 버그다).
- **반복하면서 하루를 넘겨 이어지는 초안은 반복을 버린다.** 반복과 기간을 한 건이 동시에 가질 수
  없다. 시각은 입력에 적힌 확인 가능한 사실이고 반복은 유추한 수식어라, 확인할 수 있는 쪽을 남긴다.
- 모델이 코드펜스로 감싼 JSON을 돌려주는 경우가 있어 파싱 전에 펜스를 벗긴다. 배열 대신 일정 하나를
  통째로 준 응답은 한 건짜리 배열로 읽는다. 파싱 실패는 삼키지 않고 `IllegalStateException`으로 올린다.
- 제안마다 **지시문 이름·모델·응답 원문**(`InterpretationTrace`)을 저장한다. `NO_SCHEDULE`은 재시도
  하지 않으므로 이 기록이 없으면 오독은 영원히 보이지 않는다. 원문은 4000자로 자르고 로그에 남기지
  않는다.
