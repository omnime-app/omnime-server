-- 해석 파이프라인에 남는 사용자 글을 잠근 칸. 평문 칸은 아직 남겨 둔다.
--
-- **일정만 잠그면 절반만 막힌다.** 같은 문장이 여기 그대로 남아 pg_dump 한 벌에서 읽힌다.
-- 특히 interpretations.result는 **모델 원응답 전문**이라 제목·설명·장소가 통째로 들어 있다.
--
-- 절차는 schedules(V20260922_1202)와 같다: 칸을 더하고 → 둘 다 쓰고 → 백필이 채우고 →
-- 0건임을 확인한 뒤 다음 변경에서 평문 칸을 지운다. 되돌릴 자리는 확인 전까지다.
--
-- **여기에는 검색이 없다.** 이 표들을 글자로 찾는 질의가 하나도 없어서, schedules에서 했던 검색
-- 재설계가 필요하지 않다. 목록은 만든 시각과 상태로만 거른다.
ALTER TABLE interpretations
    ADD COLUMN original_message_enc     BYTEA,
    ADD COLUMN proposed_title_enc       BYTEA,
    ADD COLUMN proposed_description_enc BYTEA,
    ADD COLUMN proposed_location_enc    BYTEA,
    ADD COLUMN result_enc               BYTEA;

COMMENT ON COLUMN interpretations.result_enc IS
    '모델 원응답 전문. 길이를 자른 값이 들어와 유효한 JSON이 아닐 수 있다 — 잠그기 전과 같다';

ALTER TABLE interpretation_jobs
    ADD COLUMN input_text_enc BYTEA;

ALTER TABLE integration_received_messages
    ADD COLUMN body_enc BYTEA;
