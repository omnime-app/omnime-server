# Product

Omnime는 여러 곳에 흩어진 일정 정보를 한 캘린더로 모으는 서비스이고, 이 저장소는 그 백엔드다.
클라이언트는 `omnime-ios`다.

## 서버의 역할

- 멀티모달 입력(텍스트/이미지, 이후 문서 — 아직 구현 없음)을 받아 일정 초안으로 정규화한다.
  음성은 기기가 받아쓴 글로 오고 출처만 `voice`다 — 소리는 서버에 오지 않는다.
- 확정된 일정을 저장하고 조회한다.
- AI 제공자 가용성을 흡수해서 클라이언트가 provider 장애를 알지 못하게 한다.

## 현재 구현된 것

`POST /v1/schedule-interpretations` 하나. 텍스트와 이미지 URL을 받아 `ScheduleDraft`
(title, startAt, endAt, location, confidence)를 돌려준다.

## 도메인 분리

`Schedule` = 확정된 일정.
`ScheduleDraft` = AI가 해석한 제안. confidence를 갖는다.
둘을 status 하나로 합치지 않는다. iOS의 `CalendarEvent` / `AIAction` 분리와 같은 선이다.

confidence 임계값에 따른 자동/확인 분기는 **클라이언트(iOS AI Inbox)의 정책**이다. 서버는 confidence를
정직하게 계산해 내려보내는 것까지 책임진다.

## MVP 범위 밖

결제/구독, 실시간 푸시, 멀티테넌시.
