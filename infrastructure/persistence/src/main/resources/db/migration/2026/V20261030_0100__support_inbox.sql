-- 문의·신고함(기획 2026-10-28). 앱이 문의마다 중간 안내와 답을, 내 신고마다 중간 안내와 남긴 말을 보인다. 읽지 않은 것은 "운영자가 마지막으로
-- 말한 때(답한 때·처리한 때 또는 마지막 중간 안내)가 마지막으로 연 때보다 뒤"다.

-- 문의의 읽은 때는 이제 "주인이 상세를 마지막으로 연 때"다. 답이 오기 전에 열어도 적는다 — 중간 안내를 읽은 것도 읽은 것이라서다. 그래서
-- 답이 있어야 적을 수 있다는 제약을 걷는다. 이미 적힌 값(답을 처음 연 때)은 그대로 두어도 뜻이 맞다 — 그 뒤에 온 말이 없으면 읽은 것이다.
ALTER TABLE inquiries RENAME COLUMN answer_seen_at TO seen_at;
ALTER TABLE inquiries DROP CONSTRAINT ck_inquiries_answer_seen_needs_answer;

-- 읽지 않은 문의는 더는 "답했고 읽은 때가 비었다"로 고를 수 없다(중간 안내의 때를 함께 봐야 한다). 세기는 내 문의를
-- idx_inquiries_user_created_at으로 읽고 문의마다 건(ux_support_cases_inquiry)과 그 안내(idx_support_progress_notes_case)를 찾는다 —
-- 한 사람의 문의는 하루 상한이 있어 적다.
DROP INDEX idx_inquiries_unread_answer;

-- 신고의 읽은 때. 문의와 같은 뜻이다. 이미 처리된 신고는 처리한 때로 채운다 — 신고한 사람은 "신고를 처리했어요" 알림을 이미 받았고,
-- 비워 두면 새 앱에서 지난 신고마다 점이 켜진다.
ALTER TABLE reports
    ADD COLUMN seen_at TIMESTAMPTZ;
UPDATE reports SET seen_at = resolved_at WHERE status <> 'PENDING';

-- 내 신고 목록은 내 것, 새것부터이고 커서가 (created_at, id)다. 읽지 않은 신고 세기도 이것으로 내 신고를 읽는다.
CREATE INDEX idx_reports_reporter_created ON reports (reporter_id, created_at, id);

-- 신고 하나의 중간 안내는 같은 대상의 신고 건들에서 찾는다. 열린 건에만 있던 색인(ux_support_cases_open_target)으로는 닫힌 건을 찾지
-- 못한다.
CREATE INDEX idx_support_cases_report_target ON support_cases (target_type, target_id) WHERE kind = 'REPORT';
