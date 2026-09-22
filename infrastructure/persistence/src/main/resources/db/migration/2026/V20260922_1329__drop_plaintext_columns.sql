-- 평문 칸을 지운다. **되돌릴 수 없는 자리다.**
--
-- 절차는 이랬다: 칸을 더하고 → 둘 다 쓰고 → 백필이 채우고 → **0건임을 확인하고** → 지운다.
-- 마지막 확인을 2026-09-22 운영 DB에서 마쳤다 — 다섯 질의가 전부 0을 돌려줬다.
--
--   SELECT count(*) FROM schedules                     WHERE title_enc IS NULL;
--   SELECT count(*) FROM schedule_steps                WHERE title_enc IS NULL;
--   SELECT count(*) FROM interpretations               WHERE proposed_title_enc IS NULL AND proposed_title IS NOT NULL;
--   SELECT count(*) FROM interpretation_jobs           WHERE input_text_enc IS NULL AND input_text IS NOT NULL;
--   SELECT count(*) FROM integration_received_messages WHERE body_enc IS NULL;
--
-- **이 마이그레이션 뒤로는 옛 앱 서버로 돌아갈 수 없다.** 그 코드는 title을 읽는데 칸이 없다.
-- 되돌려야 한다면 백업에서 복원하는 길뿐이다.
--
-- 칸 이름을 title로 되돌리지 않는다. 이름이 title_enc면 새 질의를 짜는 사람이 **여기에 LIKE를 걸면
-- 안 된다**는 것을 이름만 보고 안다 — 주석보다 오래 간다.
ALTER TABLE schedules
    DROP COLUMN title,
    DROP COLUMN description,
    DROP COLUMN location,
    ALTER COLUMN title_enc SET NOT NULL;

ALTER TABLE schedule_steps
    DROP COLUMN title,
    ALTER COLUMN title_enc SET NOT NULL;

ALTER TABLE interpretations
    DROP COLUMN proposed_title,
    DROP COLUMN proposed_description,
    DROP COLUMN proposed_location,
    DROP COLUMN original_message,
    DROP COLUMN result;

ALTER TABLE interpretation_jobs
    DROP COLUMN input_text;

-- body_enc 에는 NOT NULL을 걸지 않는다. **빈 본문과 없는 본문이 다른 뜻이다** — 제공자가 본문 없이
-- 보낸 것과 빈 문자열을 보낸 것을 가르는 시험이 이미 있다(keepsAnEmptyBodyDistinctFromAMissingOne).
ALTER TABLE integration_received_messages
    DROP COLUMN body;
