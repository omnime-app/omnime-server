-- AI 대화에서 앞 턴을 번호로 가리키는 말("아니 4시로", "2번 11시로")을 풀기 위한 두 가지.
--
-- 1) interpretation_job_earlier: 대화 요청(잡)마다 모델에게 보인 앞 턴(EARLIER)의 번호 표. 워커가 앞 턴을 그린 뒤 모델을 부르기
--    전에 남기고, 다시 돈 시도는 갈아 끼운다. 끝난 요청을 되짚을 때 "2번"이 무엇이었는지가 남고, 번호를 푸는 일이 모델이 본 표
--    그대로를 쓴다.
--    items는 [{"number":2,"kind":"SCHEDULE"|"PROPOSAL","id":…}, …] JSON 배열이다. id만 남는다 — 제목·시각은 남기지 않는다(그린
--    글은 사용자 일정의 제목이라 남기면 봉인해야 하고, 되짚는 데는 id로 충분하다). 원소로 질의할 일이 없어 별도 테이블도 JSONB도
--    쓰지 않는다(interpretation_job_views.items와 같다). 가리킨 일정·제안이 지워져도 표는 그대로다 — 그래서 참조하지 않는다.
--    앞 턴이 없는 요청(대화 요청이 아님, 첫 턴, 번호 붙일 줄 없음)에는 행이 없다.
CREATE TABLE interpretation_job_earlier (
    job_id  UUID PRIMARY KEY REFERENCES interpretation_jobs(id) ON DELETE CASCADE,
    items   TEXT NOT NULL
);

-- 2) interpretations.corrected_by_id: 대기 중인 새 일정 제안을 대화에서 고쳐 말하면 고친 값으로 새 제안이 생기고 옛 제안은
--    status = 'CORRECTED'가 된다(status는 VARCHAR라 새 값에 스키마 변경이 없다). 이 칸이 옛 제안에서 새 제안을 가리킨다 — 앱이 대화에서
--    옛 카드를 "고쳐졌어요"로 접는다. 새 제안이 지워지면 링크만 비운다.
ALTER TABLE interpretations
    ADD COLUMN corrected_by_id UUID REFERENCES interpretations(id) ON DELETE SET NULL;
