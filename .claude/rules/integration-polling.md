---
paths:
  - "domain/integration/src/main/java/**/poll/**"
  - "infrastructure/integration/src/main/java/**/band/**"
  - "infrastructure/persistence/src/main/java/**/JdbcPolledRooms.java"
  - "app/api/src/main/java/**/IntegrationPollWorker.java"
---

# 푸시가 없는 연동 — 주기적으로 읽기

네이버 밴드는 새 글을 알려 주는 웹훅·게이트웨이가 없다. 서버가 고른 방을 물으러 간다. 규칙은
`integrations.md`를 따르고, 여기는 주기 읽기에만 있는 것이다.

- **어댑터가 곧 스위치다.** `RoomPostReader` 빈이 있는 제공자만 `PollDueRooms`가 읽는다. 푸시가 있는
  제공자(Slack·Webex·Discord)를 여기로 옮기지 않는다 — 한도에 막히고(Slack 분당 1회) 얻는 것이 없다.
- **받기와 싣기를 나눈다.** 읽은 결과(보낼 글·지문·다음 차례)는 `recordPoll` 한 트랜잭션이다. 싣기는
  `DispatchPolledMessages`가 상자에서 한다. 이 경계를 합치면 싣다 죽었을 때 제공자를 다시 부른다.
- **상자는 원칙의 예외다.** 수신 경로는 선별 전의 남의 글을 저장하지 않는데, 상자만 제공자를 다시
  부르지 않으려고 잠깐 둔다. 본문은 잠그고, 실으면 곧바로 지운다. 머무는 곳을 늘리지 않는다.
- **새 글 판정은 지문이다.** 고친 시각이 없는 제공자라 본문 SHA-256을 견준다. 외부 id는
  `글 id#지문 앞 16자` — 글 id만 쓰면 수신 저장 유니크가 고친 판을 튕긴다.
- **"같은 방은 한 번만 받기"에서 빠진다.** 웹훅 제공자는 방에서 받을 사람을 찾아 본문·관문을 한 번 돌리지만,
  밴드는 읽기 자체가 연동마다(자기 요금제 간격·자기 지문) 돌아 받는 사람이 읽어 온 연동 하나다. 남이 읽은 글을
  나눠 받으면 아래 "처음 보는 방" 규칙이 그 사람에게 깨진다. 묶으려면 방 상태를 방 단위로 다시 짜야 한다.
- **처음 보는 방은 싣지 않는다.** 지문만 적는다(연결 전 글을 가져오지 않는다 — 2026-09-25 결정).
  방을 빼면 `retainOnly`로 상태를 지워, 다시 고를 때도 처음 보는 방이 된다.
- **방 상태의 키는 `(connection_id, external_room_id)`다.** `integration_rooms.id`에 매달지 않는다 —
  방 선택은 지우고 다시 넣어 id가 매번 바뀐다.
- **연동 행을 지우지 않는 경로는 손으로 지운다.** 탈퇴(`IntegrationWithdrawalTeardown`·익명화)는 연동
  행을 남기므로 외래 키가 상태를 지워 주지 않는다.
- **간격은 요금제다**(`plans.*.integration-poll-interval`, 무료 2h·구독 30m). 실패는 두 배씩, 최대
  `integration.poll.max-backoff`. 토큰 거절(밴드 10401)만 재연결로 내린다.
- **토큰이 주소에 실린다.** 연결 실패 예외는 `IntegrationTokenInQuery.redact`한 메시지만 옮기고 원인을
  달지 않는다.
