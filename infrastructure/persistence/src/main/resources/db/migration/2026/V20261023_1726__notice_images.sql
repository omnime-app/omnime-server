-- 공지에 넣는 사진(2026-10-23). 공지 본문은 마크다운이고, 본문 속 ![설명](주소)의 주소가 이 표의 url이다.
--
-- assets 표를 쓰지 않는 이유는 assets.user_id가 users를 가리키기 때문이다 — 올리는 사람은 관리자이고 관리자는 사용자 계정이
-- 아니다. 공지는 모두에게 보이는 글이라 사진도 공개 버킷에 놓고 만료 없는 주소를 준다.
--
-- url을 저장하는 이유: 본문에 이미 그 주소 그대로 적혀 있다. 공개 주소의 앞부분이 바뀌면 본문의 주소도 함께 낡으므로,
-- 여기서 object_key로 다시 만들어 맞추는 것보다 적힌 주소로 찾는 편이 어긋나지 않는다.
--
-- notice_id가 비어 있으면 아직 어느 공지에도 묶이지 않은 사진이다(올렸지만 저장 전, 글에서 뺐음, 공지가 지워짐). 하루가 지나도록
-- 묶이지 않은 것은 정리 작업이 저장소와 함께 지운다. 공지를 지우면 묶음만 풀린다(SET NULL) — 저장소 삭제는 정리 작업 한 곳에서만 한다.
CREATE TABLE notice_images (
    id          UUID PRIMARY KEY,
    notice_id   UUID NULL REFERENCES notices (id) ON DELETE SET NULL,
    object_key  VARCHAR(1024) NOT NULL,
    url         VARCHAR(2048) NOT NULL,
    mime_type   VARCHAR(64) NOT NULL,
    size_bytes  BIGINT NOT NULL CHECK (size_bytes > 0),
    width       INT NOT NULL CHECK (width > 0),
    height      INT NOT NULL CHECK (height > 0),
    status      VARCHAR(16) NOT NULL CHECK (status IN ('PENDING', 'UPLOADED')),
    uploaded_by UUID NOT NULL REFERENCES admins (id),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX uq_notice_images_url ON notice_images (url);
CREATE INDEX idx_notice_images_notice_id ON notice_images (notice_id);
-- 정리 작업이 "묶이지 않은 것 중 오래된 것"을 찾는다. 묶인 사진은 이 색인에 들어가지 않는다.
CREATE INDEX idx_notice_images_unlinked_created_at ON notice_images (created_at) WHERE notice_id IS NULL;
