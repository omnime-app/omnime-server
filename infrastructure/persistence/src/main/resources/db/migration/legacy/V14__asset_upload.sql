-- presigned 업로드 흐름을 지원하기 위해 assets에 상태와 선언된 크기를 추가한다.
-- 완료 통보를 받지 못한 PENDING 행이 남는 것은 정상이다(정리 배치는 별도 작업).
ALTER TABLE assets
    ADD COLUMN status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN size_bytes BIGINT NOT NULL DEFAULT 0;
