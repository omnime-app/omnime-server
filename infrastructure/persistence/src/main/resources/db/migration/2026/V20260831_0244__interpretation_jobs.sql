-- 받아 둔 입력 하나를 AI 해석으로 넘기기 위한 잡. 수신과 해석 사이에 이 줄이 생기면서 둘이 같은
-- 요청 안에 묶여 있지 않아도 된다 — Slack의 3초 제한 안에서 끝나야 하는 것은 메시지를 저장하고
-- 잡 하나를 남기는 것까지다.
--
-- 이 테이블이 진실이고 Redis 큐는 속도다. 큐가 통째로 사라져도 status만으로 남은 일이 전부
-- 복구된다(복구 스윕). 그래서 큐에는 잡 id만 싣고 입력 본문은 여기에만 둔다.
--
-- input_object_keys는 URL이 아니라 객체 키다. 업로드 자산의 읽기 주소는 만료되는 presigned GET이라
-- (기본 1시간) 주소를 잡에 저장하면 재시도가 늦어졌을 때 이미 죽은 주소로 해석을 시도한다. 주소는
-- 실행 시점에 AssetStorage가 발급한다.
--
-- 모달리티 컬럼을 따로 두지 않는다. 텍스트인지 이미지인지는 input_object_keys가 비었는지 하나로
-- 정해지고, input_source가 직접 입력일 때 그 값을 겸한다('text' | 'image' | <provider_key>).
-- 두 군데 두면 어긋나고, 어긋나면 어느 쪽이 맞는지 알 방법이 없다.
CREATE TABLE interpretation_jobs (
    id                UUID PRIMARY KEY,
    user_id           UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    -- 'text' | 'image' | 연동 제공자 키. 자동화 설정의 입력 출처와 같은 열린 키다.
    input_source      VARCHAR(32) NOT NULL,
    input_text        TEXT,
    -- 객체 키의 JSON 배열. 배열 하나를 원소로 질의할 일이 없어 별도 테이블도 JSONB도 쓰지 않는다.
    input_object_keys TEXT,
    source_message_id UUID REFERENCES integration_received_messages(id) ON DELETE CASCADE,
    -- PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED.
    --
    -- NO_SCHEDULE은 FAILED가 아니다. 잡담 메시지는 실패가 아니라 정상적으로 일정이 없는 것이고,
    -- 메신저를 물리면 이쪽이 대다수다. 섞으면 다시 돌려도 같은 답이 나오는 입력을 한도까지
    -- 재시도한다.
    status            VARCHAR(32) NOT NULL,
    attempts          INT NOT NULL DEFAULT 0,
    last_error        TEXT,
    -- 해석 결과로 남은 제안(interpretations). 제안이 지워져도 잡의 이력은 남는다.
    interpretation_id UUID REFERENCES interpretations(id) ON DELETE SET NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    started_at        TIMESTAMPTZ,
    finished_at       TIMESTAMPTZ
);

-- 제공자의 재전송이 같은 메시지를 두 번 해석하게 두지 않는다. 수신 저장이 이미 한 번 걸러 내지만
-- 그 검사는 동시 요청 둘을 모두 통과시킬 수 있다 — 판정은 여기서 DB가 한다. 직접 입력은
-- source_message_id가 NULL이고, NULL은 유니크에서 서로 다른 값이므로 부분 인덱스로 둔다.
CREATE UNIQUE INDEX ux_interpretation_jobs_source_message
    ON interpretation_jobs(source_message_id)
    WHERE source_message_id IS NOT NULL;

-- 복구 스윕이 1분마다 여는 질의 둘. 끝난 잡은 다시 보지 않으므로 부분 인덱스로 두어 테이블이
-- 쌓여도 인덱스는 "아직 안 끝난 것"만큼만 커진다.
CREATE INDEX idx_interpretation_jobs_pending
    ON interpretation_jobs(created_at)
    WHERE status = 'PENDING';

CREATE INDEX idx_interpretation_jobs_running
    ON interpretation_jobs(started_at)
    WHERE status = 'RUNNING';
