-- 있는 여정의 코스를 고치는 AI 제안(EDIT_COURSE). 하위 작업 고치기(step_edits_enc·steps_before_enc)와 같은 자리다.
--
--   course_edits_enc   고칠 줄들(더하기·바꾸기·빼기, 가리킨 말·맞춘 줄 id·그때 값)과 찾지 못해 건너뛴 줄 — JSON. 사용자가 말한
--                      곳이라 봉인한다. 코스 고치기 제안과, 대기 중인 새 여정을 대화에서 고친 제안(건너뛴 줄만)에 있다.
--   course_before_enc  반영하기 직전의 코스 — JSON. 되돌리기의 재료다. 수락한 코스 고치기에만 있다.
--
-- 옛 행은 둘 다 비어 있고, 고칠 것이 없는 것으로 읽힌다.
ALTER TABLE interpretations
    ADD COLUMN course_edits_enc BYTEA,
    ADD COLUMN course_before_enc BYTEA;
