-- 사진 이어 찾기(2026-11-02, 기획 omni-photo-continue Q1 ①). 한 응답이 만드는 카드는 15개까지라, 사진에 일정이 더 있으면 [남은 일정 찾기]로
-- 앞 요청의 사진·글을 다시 읽어 "어디까지 만들었는지" 이후만 찾는다. 요청 하나에 기준은 하나뿐이라 요청 줄에 칸 둘을 붙인다 — 새 표는 없다.
--
-- continue_after: 사진에서 다 만들지 못한 데의 기준 — 마지막으로 만든 카드의 시작. 종일 일정은 그날 0시(사용자 시간대)로 센다.
--   시각 하나(timestamptz)로 두는 까닭: 도구가 줄 세우고 거르는 기준이 이미 "종일 = 그날 0시"로 접은 시각이라, 종일인지 표시를 따로 들어도
--   거르기는 달라지지 않는다. 비교는 시각끼리라 시간대를 바꿔도 순서가 흔들리지 않는다.
--   묶음 제안이 "더 있음"으로 끝난 사진 요청만 갖고, 실행이 끝날 때 적는다.
-- continues_request_id: 이 요청이 이어 찾은 앞 요청. 앞 요청이 지워지면(보관함에서 버림·계정 정리) 비워진다 — 기록은 남기고 없는 요청을
--   가리키지 않는다(retried_from_job_id와 같다). 이어 찾은 요청이 있는지 묻는 조회는 아래 유일 색인을 탄다.
ALTER TABLE interpretation_jobs
    ADD COLUMN continue_after TIMESTAMPTZ,
    ADD COLUMN continues_request_id UUID REFERENCES interpretation_jobs (id) ON DELETE SET NULL;

-- 한 요청은 한 번만 이어 찾는다(두 번 누름·두 기기). 앞에서 한도 잠금 안에 먼저 보지만 마지막 판정은 이 색인이다. 붙잡힌 것·기다리는 것·
-- 더 찾지 못하고 끝난 것(NO_SCHEDULE)도 한 번 이은 것이다. **실패(FAILED)만 자리를 비운다** — 제공자 오류·시간 초과로 아무것도 읽지 못한
-- 이어 찾기가 버튼까지 없애면 사용자는 사진을 다시 올리는 길밖에 없다. 상태가 조건에 들어 있어 실패로 끝나면 색인 항목이 저절로 빠진다.
CREATE UNIQUE INDEX ux_interpretation_jobs_continues_once
    ON interpretation_jobs (continues_request_id)
    WHERE continues_request_id IS NOT NULL
      AND status <> 'FAILED';
