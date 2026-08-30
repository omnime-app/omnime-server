-- 외부 캘린더의 일정 하나와 우리 일정 하나를 묶는 링크. 지금까지 iOS가 기기 로컬(UserDefaults)에
-- 들고 있던 대응표를 서버로 옮긴다. 기기가 들고 있으면 재설치·기기 교체에서 사라지고, 같은 계정의
-- 두 기기가 서로 다른 대응표를 갖는다 — 그러면 같은 일정이 두 번 미러링된다.
--
-- 이 테이블은 **제공자 중립**이다. 지금 붙는 것은 애플 로컬 캘린더뿐이지만, 나중에 구글·아웃룩을
-- 서버가 직접 동기화할 때 같은 테이블을 쓴다. 그래서 애플에만 있는 개념을 컬럼 이름에 넣지 않는다.
CREATE TABLE calendar_sync_links (
    id                   UUID PRIMARY KEY,
    user_id              UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider_key         VARCHAR(32) NOT NULL REFERENCES integration_providers(provider_key),
    -- NULL이 정상이다. 애플 로컬 캘린더는 **기기**가 EventKit으로 읽으므로 서버가 들고 있을 OAuth
    -- 연결이 없다. 구글은 서버가 integration_connections의 토큰으로 읽으므로 그 연결을 가리킨다.
    -- "누가 읽는가"의 차이이고, 링크 자체는 그 차이를 몰라도 된다.
    connection_id        UUID REFERENCES integration_connections(id) ON DELETE CASCADE,
    -- 한 제공자 안에서 캘린더가 여럿일 수 있다(애플의 "집"/"업무", 구글의 여러 캘린더). 어느 캘린더에서
    -- 온 일정인지 모르면 사용자가 캘린더 하나를 동기화에서 빼도 그 일정들을 찾아낼 수 없다.
    -- 캘린더 구분이 없는 제공자를 위해 NULL을 허용한다.
    external_calendar_id VARCHAR(255),
    external_event_id    VARCHAR(255) NOT NULL,
    schedule_id          UUID NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,
    -- content_hash가 아니라 remote_version이다. 애플 로컬 캘린더는 변경 표시를 주지 않아 앱이 내용
    -- 해시를 떠서 넣지만, 구글은 etag를, CalDAV도 etag를 준다. 하는 일은 셋 다 같다 — "지난번에 본
    -- 그 버전인가"를 문자열 하나로 비교한다. 이름이 구현을 박제하면 구글을 붙일 때 "해시 칼럼에
    -- etag를 넣는" 코드가 되고, 다음 사람은 그게 버그인지 의도인지 알 수 없다.
    remote_version       VARCHAR(255) NOT NULL,
    -- 제공자가 알려 주는 원격 수정 시각. 주지 않는 제공자가 있어 NULL을 허용한다. 없다고 해서
    -- 비교가 불가능한 것은 아니다 — remote_version이 그 일을 한다.
    remote_updated_at    TIMESTAMPTZ,
    last_synced_at       TIMESTAMPTZ NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    -- 링크의 정체성은 "누구의, 어느 제공자의, 어느 외부 일정인가"다. connection_id를 넣지 않는 이유는
    -- 애플 로컬에 연결이 없어 NULL이 되고, NULL은 유니크 제약에서 서로 다른 값으로 취급되어 같은
    -- 외부 일정이 몇 번이든 들어올 수 있기 때문이다. 묶음 upsert가 이 키로 충돌을 판정한다.
    UNIQUE (user_id, provider_key, external_event_id)
);

-- 앱이 매번 여는 질의는 "내 것 중 이 제공자의 링크 전부"다(3개월 창 한 번 대조).
CREATE INDEX idx_calendar_sync_links_user_provider ON calendar_sync_links(user_id, provider_key);

-- 일정이 지워지면 링크도 사라진다(FK CASCADE). 그 반대 방향 — 링크를 지우면 일정도 지울지 — 는
-- 여기서 정하지 않는다.
CREATE INDEX idx_calendar_sync_links_schedule ON calendar_sync_links(schedule_id);

-- 이 테이블이 담지 않는 것: 충돌 해결 규칙(어느 쪽이 이기는가), 삭제 전파 여부(외부에서 지우면
-- 우리 일정도 지우는가), 동기화 주기. 셋 다 제공자마다 다르고 지금 정하면 애플 하나만 보고 정하는
-- 것이 된다. 링크는 "이 외부 일정과 이 우리 일정이 같은 것이고, 마지막으로 본 버전은 이것"까지만
-- 기록한다. 정책이 필요해지면 그때 정책이 사는 자리를 따로 만든다.
