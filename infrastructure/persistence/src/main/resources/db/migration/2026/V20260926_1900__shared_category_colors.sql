-- "공유" 종류의 색 — 공유받은 일정이 달력에 보이는 색. 받은 일정의 종류는 소유자만 정해서 받은 사람에게는 이 색 하나로
-- 보인다. 사람마다 한 행이고, 바꾼 적이 없으면 행이 없다(기본 #FFB937은 코드가 채운다). 일정에 붙이는 종류가 아니라서
-- schedule_categories와 따로 둔다 — 거기 섞으면 옛 앱이 이 행을 보통 종류로 읽어 일정에 고를 수 있게 된다.
CREATE TABLE shared_category_colors (
    user_id    UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    color      VARCHAR(16) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
