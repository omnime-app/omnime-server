-- 공지사항 목록/상세 조회.
--
-- pinned DESC + published_at DESC 인덱스는 목록의 정렬(고정 우선, 그다음 발행일 최신순)을
-- 인덱스 스캔만으로 처리하기 위한 것이다. published_at 단독 조건(미발행 제외) 검색도 이 인덱스의
-- 선두 컬럼 없이 스캔해야 하지만, 공지 테이블 규모상 시퀀셜 스캔으로도 충분하다고 보고 별도
-- 인덱스는 추가하지 않는다.
CREATE TABLE notices (
    id           UUID PRIMARY KEY,
    title        VARCHAR(200) NOT NULL,
    content      TEXT NOT NULL,
    pinned       BOOLEAN NOT NULL DEFAULT FALSE,
    published_at TIMESTAMPTZ NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_notices_pinned_published_at ON notices(pinned DESC, published_at DESC);
