-- 메신저에서 들어온 메시지가 일정 얘기인지 가르는 기준점. 판정은 이 문장들과의 코사인 유사도로 한다.
--
-- **코드가 아니라 테이블에 두는 이유는 이 값이 튜닝 대상이기 때문이다.** 어떤 문장이 기준으로 좋은지는
-- 실제로 들어오는 대화를 보고서야 알 수 있고, 그때마다 배포를 다시 하면 튜닝을 못 한다. 행을 넣고
-- embedding을 비워 두면 서버가 다음 기동에 채운다.
-- 스키마를 못박는다. 확장은 데이터베이스당 하나이고, 적지 않으면 search_path의 첫 스키마에 깔린다 —
-- 기본 스키마를 바꿔 Flyway를 돌리는 순간 vector 타입을 찾지 못하는 자리가 생긴다.
CREATE EXTENSION IF NOT EXISTS vector SCHEMA public;

CREATE TABLE interpretation_relevance_anchors (
    id         UUID PRIMARY KEY,
    -- SCHEDULE = 일정 얘기의 본, CHITCHAT = 잡담의 본. 잡담 쪽을 함께 두는 이유는 한쪽만으로는
    -- 임계값이 서지 않기 때문이다. "회의 재밌었어요"는 일정 문장과도 꽤 닮아서, 잡담과 더 닮았다는
    -- 것까지 봐야 걸러진다.
    kind       VARCHAR(16) NOT NULL,
    text       TEXT NOT NULL,
    -- NULL로 시작한다. 임베딩은 외부 호출이라 마이그레이션이 채울 수 없고, 서버가 이 열이 빈 행을
    -- 보면 그때 불러 채운다. 문장을 고치면 이 열을 NULL로 되돌려 다시 채우게 한다.
    embedding  vector(384),
    -- 어느 모델로 뜬 벡터인지. 모델이 바뀌면 좌표계가 통째로 달라져 이전 벡터와 비교하면 안 된다.
    model      VARCHAR(64),
    -- 지우지 않고 끈다. 어떤 문장을 왜 뺐는지가 다음 튜닝의 근거다.
    active     BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (kind, text)
);

-- 서버가 기동 때 여는 질의는 "켜져 있는 것 전부" 하나뿐이다.
CREATE INDEX idx_relevance_anchors_active ON interpretation_relevance_anchors(active);

-- 시작값. 실제 대화를 보고 고칠 것을 전제로 한 첫 세트이지 확정된 목록이 아니다.
INSERT INTO interpretation_relevance_anchors (id, kind, text) VALUES
    (gen_random_uuid(), 'SCHEDULE', '내일 오후 3시에 회의합시다'),
    (gen_random_uuid(), 'SCHEDULE', '금요일 저녁에 회식 어때요?'),
    (gen_random_uuid(), 'SCHEDULE', '9월 15일 신입생 오리엔테이션 안내드립니다'),
    (gen_random_uuid(), 'SCHEDULE', '다음 주 월요일까지 제출해 주세요'),
    (gen_random_uuid(), 'SCHEDULE', '약속 시간을 좀 미룰 수 있을까요?'),
    (gen_random_uuid(), 'SCHEDULE', '이번 주말에 같이 밥 먹자'),
    (gen_random_uuid(), 'SCHEDULE', '세미나는 2시부터 대강당에서 진행됩니다'),
    (gen_random_uuid(), 'SCHEDULE', '회의 일정 잡아서 캘린더로 공유드릴게요'),
    (gen_random_uuid(), 'SCHEDULE', '예약이 확정되었습니다. 방문 일자를 확인해 주세요'),
    (gen_random_uuid(), 'SCHEDULE', '내일 모임은 취소됐어요'),
    (gen_random_uuid(), 'SCHEDULE', '회의가 4시로 변경되었습니다'),
    (gen_random_uuid(), 'SCHEDULE', '장소가 3층 회의실로 바뀌었습니다'),
    (gen_random_uuid(), 'CHITCHAT', 'ㅋㅋㅋㅋㅋ 진짜 웃기다'),
    (gen_random_uuid(), 'CHITCHAT', '아니 그게 말이 돼?'),
    (gen_random_uuid(), 'CHITCHAT', '밥 먹었어?'),
    (gen_random_uuid(), 'CHITCHAT', '이거 봤어? 링크 보낼게'),
    (gen_random_uuid(), 'CHITCHAT', 'ㅇㅇ 알겠어'),
    (gen_random_uuid(), 'CHITCHAT', '오늘도 고생하셨습니다'),
    (gen_random_uuid(), 'CHITCHAT', '좋은 아침입니다!'),
    (gen_random_uuid(), 'CHITCHAT', '넵 확인했습니다 감사합니다'),
    (gen_random_uuid(), 'CHITCHAT', '그러게요 ㅎㅎ'),
    (gen_random_uuid(), 'CHITCHAT', '점심 뭐 드셨어요?'),
    (gen_random_uuid(), 'CHITCHAT', '사진 잘 나왔네요'),
    (gen_random_uuid(), 'CHITCHAT', '주말 잘 보내세요');
