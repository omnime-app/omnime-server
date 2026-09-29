-- 자동화 모드를 셋(AUTOMATIC / SEMI_AUTOMATIC / MANUAL)에서 둘(AUTOMATIC / MANUAL)로 줄이고, 기본값을
-- AUTOMATIC으로 바꾼다(2026-09-28 결정). 코드의 AutomationMode에서 SEMI_AUTOMATIC이 사라지므로, 저장된
-- 값이 남아 있으면 읽을 때 AutomationMode.valueOf가 터져 그 사용자의 설정 조회와 해석 판정이 통째로 죽는다.
-- 모드가 저장되는 자리는 세 곳이다 — automation_settings.default_mode, automation_source_overrides.mode,
-- automation_connection_overrides.mode. 셋 다 컬럼 기본값이 없어(V13, V20260906_2309) 기본값은 코드
-- (AutomationSettings.defaults)만 바꾸면 된다.
--
-- updated_at은 건드리지 않는다. 사용자가 마지막으로 저장한 시각이지, 이 마이그레이션이 돈 시각이 아니다.

-- A1. 반자동은 어디에 있든 자동으로 옮긴다.
--
-- 반자동은 "생성은 자동, 변경·취소는 확인"이었다. 취소는 이제 모드와 무관하게 늘 묻고 변경은 조치별
-- 신뢰도 하한(0.9)을 넘어야 자동이라, 반자동을 고른 사람에게 가장 가까운 것은 자동이다. 확인으로 내리면
-- 그 사람이 자동으로 받던 생성까지 멈춘다.
UPDATE automation_settings
SET default_mode = 'AUTOMATIC'
WHERE default_mode = 'SEMI_AUTOMATIC';

UPDATE automation_source_overrides
SET mode = 'AUTOMATIC'
WHERE mode = 'SEMI_AUTOMATIC';

UPDATE automation_connection_overrides
SET mode = 'AUTOMATIC'
WHERE mode = 'SEMI_AUTOMATIC';

-- A2. 기본 모드가 MANUAL이고 재정의를 하나도 두지 않은 사용자는 기본 모드를 AUTOMATIC으로 옮긴다.
--
-- **저장된 MANUAL이 고른 값인지 깔린 기본값인지 가를 수 없다.** 설정 조회(GetAutomationSettings)가 처음
-- 읽을 때 기본값을 그대로 저장해 두므로, 화면을 한 번 열어 본 사람과 MANUAL을 직접 고른 사람이 같은 행으로
-- 남아 있다. 그래서 가를 수 있는 단서 하나만 쓴다 — 출처나 연동에 재정의를 하나라도 건 사람은 설정을 손댄
-- 사람이고, 그 사람의 MANUAL은 고른 값으로 보고 전부 그대로 둔다. 재정의가 없는 MANUAL은 대부분 깔린
-- 기본값이라 새 기본값을 따르게 한다. 직접 MANUAL만 고르고 재정의는 두지 않은 사람도 여기 함께 옮겨지는데,
-- 그 경우를 따로 가려낼 기록이 없다.
--
-- A1 뒤에 두어도 판정은 같다. A1은 재정의 행의 값을 바꿀 뿐 행을 더하거나 지우지 않는다.
UPDATE automation_settings AS settings
SET default_mode = 'AUTOMATIC'
WHERE settings.default_mode = 'MANUAL'
  AND NOT EXISTS (
      SELECT 1 FROM automation_source_overrides AS source_override
      WHERE source_override.user_id = settings.user_id
  )
  AND NOT EXISTS (
      SELECT 1 FROM automation_connection_overrides AS connection_override
      WHERE connection_override.user_id = settings.user_id
  );
