-- Omni 범위 줄이기(2026-11-06) — Omni가 더는 하지 않는 일(모임 관리·근무표·일정 공유·공유 일정 나가기·메모장·앱 설정)의 확인 카드는 실행기가
-- 없어졌다. 배포 때 기다리던 카드를 닫는다(결정 Q5). 상태는 서버가 닫은 카드와 같은 거절(DECLINED)이고 까닭은 CANNOT_SUCCEED, 닫은 한 줄은 그 일을
-- 하는 앱 화면을 알려 주는 Omni 밖 일 문장(OutsideOmni)이다. 그 뒤에 눌러도 서버가 막는다(PendingActions — 실행기 없는 종류는 없는 카드).
-- 이미 정해진 카드(실행·거절·닫힘)는 대화 기록으로 그대로 둔다.
UPDATE ai_pending_actions
   SET status = 'DECLINED',
       decided_at = now(),
       closed_reason = 'CANNOT_SUCCEED',
       closed_message = CASE
           WHEN kind IN ('create_team', 'edit_team', 'delete_team', 'restore_team', 'leave_team', 'remove_member',
                         'transfer_owner', 'team_invite', 'join_request')
               THEN '모임 관리는 Omni가 하지 않아요. ‘함께’ 탭의 모임 화면에서 할 수 있어요.'
           WHEN kind IN ('share_link', 'share_role', 'share_remove', 'share_stop', 'leave_schedule')
               THEN '일정 공유는 Omni가 하지 않아요. 일정의 ‘공유’ 메뉴에서 할 수 있어요.'
           WHEN kind IN ('write_memo', 'edit_memo', 'finish_memo')
               THEN '메모장은 Omni가 다루지 않아요. 입력창의 ‘메모장’에서 쓸 수 있어요.'
           WHEN kind = 'settings'
               THEN '설정은 Omni가 바꾸지 않아요. ‘설정’ 탭에서 바꿀 수 있어요.'
           ELSE '근무표는 Omni가 하지 않아요. 모임 화면의 ‘근무표’에서 할 수 있어요.'
       END
 WHERE status = 'PENDING'
   AND kind IN ('create_team', 'edit_team', 'delete_team', 'restore_team', 'leave_team', 'remove_member',
                'transfer_owner', 'team_invite', 'join_request',
                'share_link', 'share_role', 'share_remove', 'share_stop', 'leave_schedule',
                'write_memo', 'edit_memo', 'finish_memo',
                'settings',
                'roster_request', 'roster_cells', 'roster_action', 'roster_deadline', 'roster_guest',
                'roster_guest_conversion', 'roster_ask', 'roster_ask_answer', 'roster_swap', 'roster_swap_answer',
                'roster_swap_decision', 'roster_owner_alert', 'roster_overview', 'roster_rule_confirm',
                'roster_confirm', 'roster_session_rule', 'roster_session_brief', 'roster_session_members');

-- ✦ AI 분석은 지웠다(결정 Q7). 대기·실행 중이거나 보관함에 붙잡아 둔 분석 요청은 다시 돌 길이 없으니 내밀 것이 없던 분석으로 끝낸다 — 앱의 분석
-- 빈 화면이 그대로 그린다. 끝난 분석 기록은 그대로 둔다(사용량·보관함 표시).
UPDATE interpretation_jobs
   SET status = 'NO_SCHEDULE',
       failure_reason = 'NOTHING_TO_CHANGE',
       finished_at = now()
 WHERE purpose = 'ANALYZE'
   AND status IN ('PENDING', 'RUNNING', 'HELD', 'WAITING');
