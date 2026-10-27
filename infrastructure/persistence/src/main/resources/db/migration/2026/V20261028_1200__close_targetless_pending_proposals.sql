-- 앱 1.12.0(에이전트) 전의 "대상을 정하지 못한" 대기 카드를 닫는다(2026-10-28 화면 기획 Q4).
--
-- 옛 해석 길은 바꾸기·취소·하위 작업·코스 고치기의 대상을 못 정하면 카드를 남겨 앱의 고르기 화면(후보 고르기·다시 찾기)으로
-- 넘겼다. 에이전트는 대상을 찾아보고 정한 일정에만 카드를 내므로 그 화면이 1.12.0에서 없어진다. 1.12.0은 강제 업데이트라 옛 앱의
-- 고르기 화면을 남길 까닭이 없다 — 남은 카드는 고를 길이 없이 대기 목록에 머문다. 그래서 거절(REJECTED)로 닫는다. resolved_at은
-- 트리거가 채운다. 일정·요청 기록은 그대로다. 새 일정(CREATE)·참여 답은 대상이 없어도 되는 카드라 건드리지 않는다.
UPDATE interpretations i
   SET status = 'REJECTED'
 WHERE i.status = 'PENDING'
   AND i.type IN ('UPDATE', 'CANCEL', 'ADD_STEPS', 'EDIT_STEPS', 'EDIT_COURSE')
   AND NOT EXISTS (SELECT 1 FROM interpretation_targets t WHERE t.interpretation_id = i.id);
