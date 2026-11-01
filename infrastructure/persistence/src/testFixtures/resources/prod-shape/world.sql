-- 운영 모양 고정 데이터(모임·근무표·일정 재설계 PR-0, 설계 14절 L1·L4).
--
-- 무엇: 지금 스키마(V20261101_0649까지) 위에, 재설계가 옮겨야 하는 운영 모양을 일부러 다 담은 작은 세계. 이후 PR A~E가
--       마이그레이션 전/후 값 단언(L1)과 앱 응답 대조(L4)에 그대로 쓴다. 바꾸면 기준선을 다시 뽑아야 한다.
-- 어떻게 읽나: ProdShapeWorld(java)가 아래 표시를 풀어 넣는다 — 날짜가 실행하는 날에 따라 움직이고, 잠근 칸은 시험 열쇠로 잠근다.
--   D«+3»          기준일(서울 오늘) + 3일의 DATE
--   T«-2 09:30»    기준일 - 2일 09:30 서울(+09:00)의 TIMESTAMPTZ
--   ENC«글»        시험 열쇠(application-test.yml)로 잠근 bytea. 운영 열쇠는 쓰지 않는다
-- id: 사람이 읽을 수 있게 앞 마디로 종류를 가른다 — a1 사람 · ca 종류 · 5f 근무 시간대 · 7e 모임 · 5c 일정 · 0f 근무표 · 0a 배정 칸 ·
--     5e 바꾸기 · a5 부탁 · 50 계산 · cd 대안 · 4d 신청 날 · 7a 틀 · 9a 투표 · 1a 해석 · cc 캘린더 연결 · 1c 캘린더 이음 · 5a 공유 링크 ·
--     57 하위 작업 · ed 수정 기록 · 0c 코스 · 0b 미리 알림 · 3e 모임 일정 요청·가입 신청 · e1 메신저 연결 · e2 메신저 방.
-- 사람(닉네임): 01 지수(카페팀 모임장) 02 민지(근무자·개인 근무) 03 서연(근무자·숨긴 모임장) 04 준호(근무표에서 빠짐)
--               05 하은(카페팀을 떠남) 06 도윤(끝난·삭제 대기 모임장) 07 바깥(모임 없음, 가입 신청 중) 08 유예(탈퇴 유예)

-- ============================================================ 사람
INSERT INTO users (id, timezone, nickname, created_at, updated_at, deleted_at) VALUES
    ('a1000000-0000-4000-8000-000000000001', 'Asia/Seoul', '지수', T«-200 09:00», T«-200 09:00», NULL),
    ('a1000000-0000-4000-8000-000000000002', 'Asia/Seoul', '민지', T«-190 09:00», T«-190 09:00», NULL),
    ('a1000000-0000-4000-8000-000000000003', 'Asia/Seoul', '서연', T«-180 09:00», T«-180 09:00», NULL),
    ('a1000000-0000-4000-8000-000000000004', 'Asia/Seoul', '준호', T«-170 09:00», T«-170 09:00», NULL),
    ('a1000000-0000-4000-8000-000000000005', 'Asia/Seoul', '하은', T«-160 09:00», T«-160 09:00», NULL),
    ('a1000000-0000-4000-8000-000000000006', 'Asia/Seoul', '도윤', T«-150 09:00», T«-150 09:00», NULL),
    ('a1000000-0000-4000-8000-000000000007', 'Asia/Seoul', '바깥', T«-140 09:00», T«-140 09:00», NULL),
    -- 탈퇴 유예(deleted_at만, 익명화 전) — 사용자 파기(설계 6절)가 이 사람의 일정을 어떻게 다루는지 본다.
    ('a1000000-0000-4000-8000-000000000008', 'Asia/Seoul', '유예', T«-130 09:00», T«-130 09:00», T«-5 12:00»);

-- 가입할 때 받는 기본 종류 여섯(BuiltInCategory) — 사람마다. id는 ca0000<사람>-…-0000000000<종류 1..6>.
INSERT INTO schedule_categories (id, user_id, name, color, built_in_key, sort_order, created_at, type)
SELECT ('ca0000' || lpad(u.n::text, 2, '0') || '-0000-4000-8000-0000000000' || lpad(k.n::text, 2, '0'))::uuid,
       ('a1000000-0000-4000-8000-0000000000' || lpad(u.n::text, 2, '0'))::uuid,
       k.name, k.color, k.key, k.n - 1, T«-200 09:00», k.type
  FROM generate_series(1, 8) AS u(n)
 CROSS JOIN (VALUES (1, 'SCHEDULE', '일정', '#6366F2', 'PLAIN'),
                    (2, 'TODO', '할 일', '#21B273', 'TODO'),
                    (3, 'CHALLENGE', '챌린지', '#F2941A', 'CHALLENGE'),
                    (4, 'ANNIVERSARY', '기념일', '#E85999', 'ANNIVERSARY'),
                    (5, 'TRIP', '여행', '#1AA6AD', 'ITINERARY'),
                    (6, 'SHIFT', '근무', '#637387', 'SHIFT')) AS k(n, key, name, color, type);

-- 사람이 만든 종류: 민지의 두 번째 근무 종류(시간대 없음 — 근무 종류지만 근무가 없다), 지수의 이름 바꾼 일반 종류.
INSERT INTO schedule_categories (id, user_id, name, color, built_in_key, sort_order, created_at, type) VALUES
    ('ca000002-0000-4000-8000-000000000007', 'a1000000-0000-4000-8000-000000000002', '알바', '#8899AA', NULL, 6, T«-60 09:00», 'SHIFT'),
    ('ca000001-0000-4000-8000-000000000007', 'a1000000-0000-4000-8000-000000000001', '운동', '#33AA55', NULL, 6, T«-60 09:00», 'PLAIN');

-- 민지 ‘근무’의 근무 시간대 둘(데이·나이트). 이브닝(E)은 지웠다 — 그 시간대로 넣은 근무(5c..0203)만 남는다.
INSERT INTO category_shift_types (id, category_id, name, code, start_time, end_time, break_minutes, night, color, sort_order, created_at, updated_at) VALUES
    ('5f000002-0000-4000-8000-000000000001', 'ca000002-0000-4000-8000-000000000006', '데이', 'D', '07:00', '15:00', 30, FALSE, '#4C9AFF', 0, T«-30 09:00», T«-30 09:00»),
    -- 나이트: 끝이 시작보다 이르다(다음 날 끝남). 값을 한 번 고쳤다(updated_at) — 재설계에서 revision 1로 시작하는 줄.
    ('5f000002-0000-4000-8000-000000000002', 'ca000002-0000-4000-8000-000000000006', '나이트', 'N', '22:00', '07:00', 60, TRUE, NULL, 1, T«-30 09:00», T«-10 09:00»);

-- ============================================================ 모임
-- 7e..01 카페팀: 진행 중, 가입 승인, 초대 2회차(다시 발급). 근무표·모임 일정·투표가 모두 여기 있다.
-- 7e..02 독서모임: 끝남(ARCHIVED). 7e..03 등산모임: 삭제 대기(정리 시각 앞). 7e..04 숨긴모임: 운영자가 숨김.
-- 7e..05 정리 안 되는 모임: 삭제 대기 + 운영자 숨김 + 정리 시각이 이미 지남(설계 8절 — 지금은 영원히 정리되지 않는다).
-- 7e..06은 완전 삭제된 모임이다 — teams 행이 없고 일정에 deleted_team_id만 남는다(아래 일정 절).
INSERT INTO teams (id, name_enc, description_enc, color, visibility, join_policy, ends_at, end_policy, status, archived_at,
                   delete_requested_at, purge_at, created_at, updated_at, version, moderated_hidden_at) VALUES
    ('7e000000-0000-4000-8000-000000000001', ENC«카페팀», ENC«동네 카페 알바 모임», '#FF8A00', 'PRIVATE', 'APPROVAL', NULL, NULL, 'ACTIVE', NULL,
     NULL, NULL, T«-120 10:00», T«-20 10:00», 3, NULL),
    ('7e000000-0000-4000-8000-000000000002', ENC«독서모임», NULL, '#3366FF', 'PRIVATE', 'AUTO', T«-10 00:00», 'ARCHIVE', 'ARCHIVED', T«-10 00:05»,
     NULL, NULL, T«-100 10:00», T«-10 00:05», 2, NULL),
    ('7e000000-0000-4000-8000-000000000003', ENC«등산모임», NULL, '#22AA66', 'PRIVATE', 'AUTO', NULL, NULL, 'PENDING_DELETE', NULL,
     T«-2 18:00», T«+5 18:00», T«-90 10:00», T«-2 18:00», 1, NULL),
    ('7e000000-0000-4000-8000-000000000004', ENC«숨긴모임», NULL, '#AA22AA', 'PRIVATE', 'AUTO', NULL, NULL, 'ACTIVE', NULL,
     NULL, NULL, T«-80 10:00», T«-3 10:00», 1, T«-3 10:00»),
    ('7e000000-0000-4000-8000-000000000005', ENC«정리 안 되는 모임», NULL, '#777777', 'PRIVATE', 'AUTO', NULL, NULL, 'PENDING_DELETE', NULL,
     T«-9 10:00», T«-2 10:00», T«-70 10:00», T«-9 10:00», 1, T«-8 10:00»);

INSERT INTO team_members (team_id, user_id, role, joined_at, joined_generation) VALUES
    -- 카페팀: 모임장 지수. 민지·서연은 1회차, 준호·도윤은 2회차 초대로. 하은은 떠났다(줄 없음 — 지금은 진짜 DELETE).
    ('7e000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000001', 'OWNER', T«-120 10:00», NULL),
    ('7e000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000002', 'MEMBER', T«-110 10:00», 1),
    ('7e000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000003', 'MEMBER', T«-110 11:00», 1),
    ('7e000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000004', 'MEMBER', T«-40 10:00», 2),
    ('7e000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000006', 'MEMBER', T«-40 11:00», 2),
    ('7e000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000006', 'OWNER', T«-100 10:00», NULL),
    ('7e000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000001', 'MEMBER', T«-95 10:00», 1),
    ('7e000000-0000-4000-8000-000000000003', 'a1000000-0000-4000-8000-000000000006', 'OWNER', T«-90 10:00», NULL),
    ('7e000000-0000-4000-8000-000000000003', 'a1000000-0000-4000-8000-000000000002', 'MEMBER', T«-85 10:00», 1),
    ('7e000000-0000-4000-8000-000000000004', 'a1000000-0000-4000-8000-000000000003', 'OWNER', T«-80 10:00», NULL),
    ('7e000000-0000-4000-8000-000000000004', 'a1000000-0000-4000-8000-000000000001', 'MEMBER', T«-75 10:00», 1),
    ('7e000000-0000-4000-8000-000000000005', 'a1000000-0000-4000-8000-000000000006', 'OWNER', T«-70 10:00», NULL);

-- 초대: 모임마다 지금 회차 한 줄(덮어쓰기). 카페팀은 2회차 — 1회차 발급자·시각은 이미 사라졌다(설계 6절 초대 이력).
INSERT INTO team_invites (team_id, generation, token_hash, token_enc, code_hash, code_enc, issued_by, issued_at, expires_at, revoked_at) VALUES
    ('7e000000-0000-4000-8000-000000000001', 2, sha256('fx-token-1'::bytea), ENC«fx-token-1», sha256('fx-code-1'::bytea), ENC«CAFE2222»,
     'a1000000-0000-4000-8000-000000000001', T«-41 10:00», T«+30 10:00», NULL),
    ('7e000000-0000-4000-8000-000000000002', 1, sha256('fx-token-2'::bytea), ENC«fx-token-2», sha256('fx-code-2'::bytea), ENC«BOOK1111»,
     'a1000000-0000-4000-8000-000000000006', T«-100 10:00», T«-93 10:00», NULL),
    ('7e000000-0000-4000-8000-000000000003', 1, sha256('fx-token-3'::bytea), ENC«fx-token-3», sha256('fx-code-3'::bytea), ENC«HIKE1111»,
     'a1000000-0000-4000-8000-000000000006', T«-90 10:00», T«-83 10:00», NULL),
    ('7e000000-0000-4000-8000-000000000004', 1, sha256('fx-token-4'::bytea), ENC«fx-token-4», sha256('fx-code-4'::bytea), ENC«HIDE1111»,
     'a1000000-0000-4000-8000-000000000003', T«-80 10:00», T«-73 10:00», NULL),
    -- 삭제 대기 모임의 초대는 거둬졌다(revoked_at) — 그래도 코드 해시가 남아 그 코드를 계속 점유한다(설계 6절).
    ('7e000000-0000-4000-8000-000000000005', 1, sha256('fx-token-5'::bytea), ENC«fx-token-5», sha256('fx-code-5'::bytea), ENC«GONE1111»,
     'a1000000-0000-4000-8000-000000000006', T«-70 10:00», T«-63 10:00», T«-9 10:00»);

-- 가입 신청(바깥 → 카페팀, 2회차 초대로 대기 중)과 거절 기록(하은은 1회차에서 내보내진 적이 있다 — 회차를 참조하는 기록).
INSERT INTO team_join_requests (id, team_id, user_id, invite_generation, status, created_at, decided_at, decided_by) VALUES
    ('3e000000-0000-4000-8000-0000000000a1', '7e000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000007', 2, 'PENDING', T«-1 20:00», NULL, NULL);
INSERT INTO team_invite_denials (team_id, user_id, generation, reason, created_at) VALUES
    ('7e000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000005', 1, 'KICKED', T«-60 10:00»);

-- ============================================================ 캘린더·해석(출처)
-- 지수의 아이폰 연결(기기가 읽음)과 네이버 캘린더(서버가 가져옴). 서버 연결은 워커가 꺼진 시험에서 돌지 않는다.
INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, status, account_label, credential_kind, credential_enc,
                                  generation, connected_at, last_synced_at, created_at, updated_at) VALUES
    ('cc000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000001', 'apple_local', 'DEVICE', 'TWO_WAY', NULL, NULL, NULL, NULL,
     1, T«-50 09:00», NULL, T«-50 09:00», T«-50 09:00»),
    ('cc000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000001', 'naver_calendar', 'SERVER', 'IMPORT_ONLY', 'CONNECTED', 'jisoo',
     'APP_PASSWORD', ENC«fake-app-password», 0, T«-40 09:00», T«-1 09:00», T«-40 09:00», T«-1 09:00»);
INSERT INTO calendar_connection_calendars (connection_id, external_calendar_id, name, imports, is_export_target) VALUES
    ('cc000000-0000-4000-8000-000000000002', '/calendar/booking/', '네이버 예약', TRUE, FALSE);

-- 해석(AI 제안) — 앱에서 말로 만든 개인 일정 하나, 카페팀 메신저 방에서 온 모임 일정 하나.
INSERT INTO interpretations (id, user_id, model, prompt_version, confidence, status, created_at, type, proposed_start_at, proposed_end_at,
                             proposed_title_enc, original_message_enc, team_id, source_provider_key, source_room_id, source_room_name, resolved_by) VALUES
    ('1a000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000001', 'fx-model', 'fx-v1', 0.93, 'ACCEPTED', T«-6 09:00», 'CREATE',
     T«+4 19:00», T«+4 21:00», ENC«친구 저녁», ENC«목요일 7시 친구랑 저녁», NULL, NULL, NULL, NULL, 'a1000000-0000-4000-8000-000000000001'),
    ('1a000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000001', 'fx-model', 'fx-v1', 0.88, 'ACCEPTED', T«-5 12:00», 'CREATE',
     T«+6 19:00», T«+6 21:00», ENC«카페팀 회식», ENC«토요일 7시 회식 어때요», '7e000000-0000-4000-8000-000000000001', 'discord', 'ROOM-CAFE',
     '카페팀 공지', 'a1000000-0000-4000-8000-000000000001');

-- ============================================================ 개인 일정 — 지수(5c..01xx)
-- 공통 칸을 비우면 기본값(source MANUAL·read_only FALSE·status ACTIVE). status는 늘 ACTIVE다(CANCELLED를 쓰는 코드가 없다).
INSERT INTO schedules (id, user_id, title_enc, description_enc, location_enc, start_at, end_at, timezone, all_day, status, source,
                       recurrence_rule, recurrence_end_at, recurrence_weekdays, category_id, color, anniversary_since_year, milestone_days,
                       version, created_at, updated_at) VALUES
    -- 기본(PLAIN) 일정. 미리 알림 하나. 색은 종류를 따른다(NULL).
    ('5c000000-0000-4000-8000-000000000101', 'a1000000-0000-4000-8000-000000000001', ENC«치과», ENC«스케일링», ENC«강남역 치과», T«+1 10:00», T«+1 11:00»,
     'Asia/Seoul', FALSE, 'ACTIVE', 'MANUAL', 'NONE', NULL, NULL, 'ca000001-0000-4000-8000-000000000001', NULL, NULL, NULL, 0, T«-3 09:00», T«-3 09:00»),
    -- 종류 없는 일정(category_id NULL) — 성격은 PLAIN으로 읽힌다. 일정 자신의 색이 있다.
    ('5c000000-0000-4000-8000-000000000102', 'a1000000-0000-4000-8000-000000000001', ENC«종류 없는 약속», NULL, NULL, T«+2 15:00», T«+2 16:00»,
     'Asia/Seoul', FALSE, 'ACTIVE', 'MANUAL', 'NONE', NULL, NULL, NULL, '#123456', NULL, NULL, 0, T«-3 09:00», T«-3 09:00»),
    -- 할 일(비반복): 단계 셋, 하나는 끝냄(steps.done_at — 비반복은 이 칸에 체크한다).
    ('5c000000-0000-4000-8000-000000000103', 'a1000000-0000-4000-8000-000000000001', ENC«이사 준비», NULL, NULL, T«+3 00:00», T«+4 00:00»,
     'Asia/Seoul', TRUE, 'ACTIVE', 'MANUAL', 'NONE', NULL, NULL, 'ca000001-0000-4000-8000-000000000002', NULL, NULL, NULL, 2, T«-4 09:00», T«-1 09:00»),
    -- 할 일(반복, 매주 월·목): 단계 체크는 회차마다 step_checks에. 지난 두 회차에 체크가 있고, 지운 단계를 가리키는 고아 체크가 하나 있다.
    ('5c000000-0000-4000-8000-000000000104', 'a1000000-0000-4000-8000-000000000001', ENC«분리수거», NULL, NULL, T«-14 20:00», T«-14 20:30»,
     'Asia/Seoul', FALSE, 'ACTIVE', 'MANUAL', 'WEEKLY', NULL, '1,4', 'ca000001-0000-4000-8000-000000000002', NULL, NULL, NULL, 3, T«-14 09:00», T«-2 09:00»),
    -- 챌린지(혼자, 매일, 끝나는 날 있음): 완료는 schedule_completions.
    ('5c000000-0000-4000-8000-000000000105', 'a1000000-0000-4000-8000-000000000001', ENC«물 2리터», NULL, NULL, T«-7 00:00», T«-6 00:00»,
     'Asia/Seoul', TRUE, 'ACTIVE', 'MANUAL', 'DAILY', T«+7 00:00», NULL, 'ca000001-0000-4000-8000-000000000003', NULL, NULL, NULL, 2, T«-7 09:00», T«-2 21:00»),
    -- 챌린지(함께): 민지가 참여(CHECKER). 체크는 사람마다 schedule_member_checks, 둘 다 한 날은 completions에도 적혀 있다(TogetherChallenges).
    ('5c000000-0000-4000-8000-000000000106', 'a1000000-0000-4000-8000-000000000001', ENC«함께 만보 걷기», NULL, NULL, T«-6 00:00», T«-5 00:00»,
     'Asia/Seoul', TRUE, 'ACTIVE', 'MANUAL', 'DAILY', T«+14 00:00», NULL, 'ca000001-0000-4000-8000-000000000003', NULL, NULL, NULL, 1, T«-6 09:00», T«-6 09:00»),
    -- 기념일: 매년, 종일, 처음 해(since_year)와 며칠째(milestone).
    ('5c000000-0000-4000-8000-000000000107', 'a1000000-0000-4000-8000-000000000001', ENC«우리 처음 만난 날», NULL, NULL, T«+9 00:00», T«+10 00:00»,
     'Asia/Seoul', TRUE, 'ACTIVE', 'MANUAL', 'YEARLY', NULL, NULL, 'ca000001-0000-4000-8000-000000000004', NULL, 2019, '100,1000', 0, T«-100 09:00», T«-100 09:00»),
    -- 여정(코스 셋): 사흘 종일.
    ('5c000000-0000-4000-8000-000000000108', 'a1000000-0000-4000-8000-000000000001', ENC«부산 여행», NULL, ENC«부산», T«+10 00:00», T«+13 00:00»,
     'Asia/Seoul', TRUE, 'ACTIVE', 'MANUAL', 'NONE', NULL, NULL, 'ca000001-0000-4000-8000-000000000005', NULL, NULL, NULL, 1, T«-20 09:00», T«-19 09:00»),
    -- 반복(매주 수) + 회차 예외 둘(지움 하나·옮기며 이름 바꿈 하나). 사람이 만든 종류(운동).
    ('5c000000-0000-4000-8000-000000000109', 'a1000000-0000-4000-8000-000000000001', ENC«수영», NULL, ENC«구민 체육관», T«-21 07:00», T«-21 08:00»,
     'Asia/Seoul', FALSE, 'ACTIVE', 'MANUAL', 'WEEKLY', T«+30 00:00», '3', 'ca000001-0000-4000-8000-000000000007', NULL, NULL, NULL, 4, T«-21 09:00», T«-1 09:00»);

-- 지운 개인 일정 둘(앱에서 지움 · 제안으로 지움) — 지운 일정 목록·되살리기의 대상. 지운 일정도 옮겨야 한다(설계 12절 "지운 줄 포함").
INSERT INTO schedules (id, user_id, title_enc, start_at, end_at, timezone, all_day, status, source, recurrence_rule, category_id,
                       version, created_at, updated_at, deleted_at, deleted_by, deleted_via) VALUES
    ('5c000000-0000-4000-8000-000000000110', 'a1000000-0000-4000-8000-000000000001', ENC«취소한 미용실», T«+2 18:00», T«+2 19:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', 'ca000001-0000-4000-8000-000000000001', 1, T«-5 09:00», T«-1 10:00», T«-1 10:00», 'a1000000-0000-4000-8000-000000000001', 'APP'),
    ('5c000000-0000-4000-8000-000000000111', 'a1000000-0000-4000-8000-000000000001', ENC«AI가 지운 회의», T«+3 14:00», T«+3 15:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', 'ca000001-0000-4000-8000-000000000001', 1, T«-6 09:00», T«-2 10:00», T«-2 10:00», 'a1000000-0000-4000-8000-000000000001', 'PROPOSAL');

-- AI 출처(앱에서 말로) — source AI·interpretation_id. 재설계에서 schedule_origins.kind = AI.
INSERT INTO schedules (id, user_id, title_enc, start_at, end_at, timezone, all_day, status, source, interpretation_id, recurrence_rule,
                       category_id, version, created_at, updated_at) VALUES
    ('5c000000-0000-4000-8000-000000000112', 'a1000000-0000-4000-8000-000000000001', ENC«친구 저녁», T«+4 19:00», T«+4 21:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'AI', '1a000000-0000-4000-8000-000000000001', 'NONE', 'ca000001-0000-4000-8000-000000000001', 0, T«-6 09:01», T«-6 09:01»);

-- 공유 일정 둘. 0113: 링크로 민지(편집)·직접 서연(보기), 메모 가림, 마지막 수정이 민지, 수정 기록 있음.
--               0114: 10-09 전 공유 일정 — updated_by·content_updated_at은 있는데 수정 기록이 한 줄도 없다(설계 3-1 백필 대상).
INSERT INTO schedules (id, user_id, title_enc, description_enc, start_at, end_at, timezone, all_day, status, source, recurrence_rule,
                       category_id, version, created_at, updated_at, updated_by, content_updated_at) VALUES
    ('5c000000-0000-4000-8000-000000000113', 'a1000000-0000-4000-8000-000000000001', ENC«가족 여행 계획», ENC«숙소 비교», T«+15 10:00», T«+15 12:00»,
     'Asia/Seoul', FALSE, 'ACTIVE', 'MANUAL', 'NONE', 'ca000001-0000-4000-8000-000000000001', 3, T«-12 09:00», T«-2 11:00»,
     'a1000000-0000-4000-8000-000000000002', T«-2 11:00»),
    ('5c000000-0000-4000-8000-000000000114', 'a1000000-0000-4000-8000-000000000001', ENC«옛 공유 일정», NULL, T«+16 10:00», T«+16 11:00»,
     'Asia/Seoul', FALSE, 'ACTIVE', 'MANUAL', 'NONE', 'ca000001-0000-4000-8000-000000000001', 2, T«-60 09:00», T«-30 11:00»,
     'a1000000-0000-4000-8000-000000000002', T«-30 11:00»);

-- 캘린더 출처 둘. 0115: 아이폰 짝으로 만든 일정(source CALENDAR, 고칠 수 있음). 0116: 서버가 가져온 일정(read_only TRUE).
INSERT INTO schedules (id, user_id, title_enc, start_at, end_at, timezone, all_day, status, source, read_only, recurrence_rule,
                       category_id, version, created_at, updated_at) VALUES
    ('5c000000-0000-4000-8000-000000000115', 'a1000000-0000-4000-8000-000000000001', ENC«아이폰에서 온 회의», T«+5 09:00», T«+5 10:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'CALENDAR', FALSE, 'NONE', 'ca000001-0000-4000-8000-000000000001', 0, T«-8 09:00», T«-8 09:00»),
    ('5c000000-0000-4000-8000-000000000116', 'a1000000-0000-4000-8000-000000000001', ENC«네이버 예약 미용실», T«+7 13:00», T«+7 14:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'CALENDAR', TRUE, 'NONE', 'ca000001-0000-4000-8000-000000000001', 0, T«-1 09:00», T«-1 09:00»);
INSERT INTO calendar_event_links (id, connection_id, schedule_id, external_calendar_id, external_event_id, origin, state, remote_version,
                                  last_synced_at, created_at, updated_at) VALUES
    ('1c000000-0000-4000-8000-000000000001', 'cc000000-0000-4000-8000-000000000001', '5c000000-0000-4000-8000-000000000115', 'ios-cal-1', 'ios-evt-1',
     'IMPORTED', 'LINKED', NULL, T«-8 09:00», T«-8 09:00», T«-8 09:00»),
    ('1c000000-0000-4000-8000-000000000002', 'cc000000-0000-4000-8000-000000000002', '5c000000-0000-4000-8000-000000000116', '/calendar/booking/',
     'naver-evt-1', 'IMPORTED', 'LINKED', 'etag-1', T«-1 09:00», T«-1 09:00», T«-1 09:00»),
    -- 기기 쪽으로 내보낸 이음(origin EXPORTED) — 출처는 MANUAL 그대로여야 한다(이음 상태로 출처를 계산하지 않는다, 설계 13절 2회차).
    ('1c000000-0000-4000-8000-000000000003', 'cc000000-0000-4000-8000-000000000001', '5c000000-0000-4000-8000-000000000101', 'ios-cal-1', 'ios-evt-2',
     'EXPORTED', 'LINKED', NULL, T«-3 09:00», T«-3 09:00», T«-3 09:00»);

-- ---- 개인 일정의 딸린 줄
INSERT INTO schedule_reminders (id, schedule_id, minutes_before) VALUES
    ('0b000000-0000-4000-8000-000000000001', '5c000000-0000-4000-8000-000000000101', 30),
    ('0b000000-0000-4000-8000-000000000002', '5c000000-0000-4000-8000-000000000107', 1440);

INSERT INTO schedule_steps (id, schedule_id, sort_order, done_at, title_enc) VALUES
    ('57000000-0000-4000-8000-000000000001', '5c000000-0000-4000-8000-000000000103', 0, T«-1 09:00», ENC«박스 사기»),
    ('57000000-0000-4000-8000-000000000002', '5c000000-0000-4000-8000-000000000103', 1, NULL, ENC«짐 싸기»),
    ('57000000-0000-4000-8000-000000000003', '5c000000-0000-4000-8000-000000000103', 2, NULL, ENC«청소»),
    ('57000000-0000-4000-8000-000000000004', '5c000000-0000-4000-8000-000000000104', 0, NULL, ENC«플라스틱»),
    ('57000000-0000-4000-8000-000000000005', '5c000000-0000-4000-8000-000000000104', 1, NULL, ENC«종이»);
-- 반복 할 일의 회차별 체크. 마지막 줄은 지운 단계(57..09, 지금 없음)를 가리키는 고아 — step_id에 FK가 없어 운영에 이런 줄이 남는다
-- (설계 12절 "고아 step_checks 정리 후 FK"). 회차 날짜는 지난 월요일·목요일과 맞지 않아도 된다 — 줄의 모양을 본다.
INSERT INTO schedule_step_checks (schedule_id, step_id, occurrence_date, done_at) VALUES
    ('5c000000-0000-4000-8000-000000000104', '57000000-0000-4000-8000-000000000004', D«-7», T«-7 20:10»),
    ('5c000000-0000-4000-8000-000000000104', '57000000-0000-4000-8000-000000000005', D«-7», T«-7 20:12»),
    ('5c000000-0000-4000-8000-000000000104', '57000000-0000-4000-8000-000000000004', D«-3», T«-3 20:10»),
    ('5c000000-0000-4000-8000-000000000104', '57000000-0000-4000-8000-000000000009', D«-14», T«-14 20:10»);

INSERT INTO schedule_completions (schedule_id, occurred_on, completed_at) VALUES
    ('5c000000-0000-4000-8000-000000000105', D«-3», T«-3 21:00»),
    ('5c000000-0000-4000-8000-000000000105', D«-2», T«-2 21:00»),
    -- 함께하는 챌린지: 둘 다 체크한 D-4만 완료로 다시 적혀 있다(TogetherChallenges가 member_checks 결과를 옮겨 적음).
    ('5c000000-0000-4000-8000-000000000106', D«-4», T«-4 22:00»);
INSERT INTO schedule_members (schedule_id, user_id, role, category_id, joined_via, joined_at, hidden_fields) VALUES
    ('5c000000-0000-4000-8000-000000000106', 'a1000000-0000-4000-8000-000000000002', 'CHECKER', 'ca000002-0000-4000-8000-000000000003', NULL, T«-6 10:00», NULL);
-- 참여 기간: 민지는 한 번 나갔다가 다시 들어왔다(닫힌 기간 + 열린 기간). 주인(지수)의 기간은 따로 적지 않는다.
INSERT INTO schedule_member_periods (schedule_id, user_id, started_at, ended_at) VALUES
    ('5c000000-0000-4000-8000-000000000106', 'a1000000-0000-4000-8000-000000000002', T«-6 10:00», T«-3 08:00»),
    ('5c000000-0000-4000-8000-000000000106', 'a1000000-0000-4000-8000-000000000002', T«-2 08:00», NULL);
INSERT INTO schedule_member_checks (schedule_id, occurred_on, user_id, checked_at) VALUES
    ('5c000000-0000-4000-8000-000000000106', D«-4», 'a1000000-0000-4000-8000-000000000001', T«-4 21:00»),
    ('5c000000-0000-4000-8000-000000000106', D«-4», 'a1000000-0000-4000-8000-000000000002', T«-4 22:00»),
    ('5c000000-0000-4000-8000-000000000106', D«-1», 'a1000000-0000-4000-8000-000000000001', T«-1 21:00»);

INSERT INTO schedule_course_stops (id, schedule_id, day, at_time, title_enc, location_enc, memo_enc, created_at) VALUES
    ('0c000000-0000-4000-8000-000000000001', '5c000000-0000-4000-8000-000000000108', D«+10», '10:00', ENC«KTX 타기», ENC«서울역», NULL, T«-20 09:00»),
    ('0c000000-0000-4000-8000-000000000002', '5c000000-0000-4000-8000-000000000108', D«+10», '15:00', ENC«해운대», ENC«해운대 해수욕장», ENC«수영복»,
     T«-20 09:00»),
    ('0c000000-0000-4000-8000-000000000003', '5c000000-0000-4000-8000-000000000108', D«+11», NULL, ENC«자유 시간», NULL, NULL, T«-20 09:00»);

-- 회차 예외: 지운 회차 하나, 옮기며 이름 바꾼 회차 하나. user_id는 주인의 복사다(FK 없음, 설계 3-2에서 지움).
INSERT INTO schedule_occurrence_overrides (schedule_id, occurrence_date, user_id, cancelled, start_at, end_at, all_day, title_enc, location_enc,
                                           created_at, updated_at) VALUES
    ('5c000000-0000-4000-8000-000000000109', D«-14», 'a1000000-0000-4000-8000-000000000001', TRUE, NULL, NULL, NULL, NULL, NULL, T«-15 09:00», T«-15 09:00»),
    ('5c000000-0000-4000-8000-000000000109', D«+7», 'a1000000-0000-4000-8000-000000000001', FALSE, T«+8 19:00», T«+8 20:00», FALSE, ENC«저녁 수영», NULL,
     T«-1 09:00», T«-1 09:00»);

-- 공유: 0113은 링크(편집)로 민지, 직접 서연(보기). 0114는 민지(편집)만.
INSERT INTO schedule_share_links (id, schedule_id, token_hash, token_enc, role, created_by, created_at, expires_at, revoked_at, hidden_fields, max_joins, label_enc) VALUES
    ('5a000000-0000-4000-8000-000000000001', '5c000000-0000-4000-8000-000000000113', sha256('fx-share-1'::bytea), ENC«fx-share-1», 'EDITOR',
     'a1000000-0000-4000-8000-000000000001', T«-12 09:30», T«+18 09:30», NULL, 'MEMO', 5, ENC«가족방»),
    -- 거둔 링크 — 이미 들어온 사람은 남는다.
    ('5a000000-0000-4000-8000-000000000002', '5c000000-0000-4000-8000-000000000114', sha256('fx-share-2'::bytea), ENC«fx-share-2», 'EDITOR',
     'a1000000-0000-4000-8000-000000000001', T«-60 09:30», NULL, T«-50 09:30», NULL, NULL, NULL);
INSERT INTO schedule_members (schedule_id, user_id, role, category_id, joined_via, joined_at, hidden_fields) VALUES
    ('5c000000-0000-4000-8000-000000000113', 'a1000000-0000-4000-8000-000000000002', 'EDITOR', NULL, '5a000000-0000-4000-8000-000000000001', T«-12 10:00», 'MEMO'),
    ('5c000000-0000-4000-8000-000000000113', 'a1000000-0000-4000-8000-000000000003', 'VIEWER', 'ca000003-0000-4000-8000-000000000001', NULL, T«-11 10:00», NULL),
    ('5c000000-0000-4000-8000-000000000114', 'a1000000-0000-4000-8000-000000000002', 'EDITOR', NULL, '5a000000-0000-4000-8000-000000000002', T«-59 10:00», NULL);
INSERT INTO schedule_member_periods (schedule_id, user_id, started_at, ended_at) VALUES
    ('5c000000-0000-4000-8000-000000000113', 'a1000000-0000-4000-8000-000000000002', T«-12 10:00», NULL),
    ('5c000000-0000-4000-8000-000000000113', 'a1000000-0000-4000-8000-000000000003', T«-11 10:00», NULL),
    ('5c000000-0000-4000-8000-000000000114', 'a1000000-0000-4000-8000-000000000002', T«-59 10:00», NULL);
-- 참여자 자신의 미리 알림.
INSERT INTO schedule_member_reminders (schedule_id, user_id, minutes_before) VALUES
    ('5c000000-0000-4000-8000-000000000113', 'a1000000-0000-4000-8000-000000000002', 60);

-- 수정 기록: 0113은 만듦 + 민지의 제목 고침. 0114는 없음(위 설명).
INSERT INTO schedule_edit_history (id, schedule_id, editor_id, kind, changes_enc, created_at) VALUES
    ('ed000000-0000-4000-8000-000000000001', '5c000000-0000-4000-8000-000000000113', 'a1000000-0000-4000-8000-000000000001', 'CREATED', ENC«[]», T«-12 09:00»),
    ('ed000000-0000-4000-8000-000000000002', '5c000000-0000-4000-8000-000000000113', 'a1000000-0000-4000-8000-000000000002', 'EDITED',
     ENC«[{"field":"TITLE","before":{"title":"가족 여행"},"after":{"title":"가족 여행 계획"}}]», T«-2 11:00»);

-- ============================================================ 개인 근무 — 민지(5c..02xx)
-- 근무 줄의 복사값(shift_code·name·color·break)과 근무 날(shift_date). 근무 판정은 지금 6곳이 따로 한다(설계 4-2).
INSERT INTO schedules (id, user_id, title_enc, start_at, end_at, timezone, all_day, status, source, recurrence_rule, category_id,
                       shift_type_id, shift_code, shift_name, shift_color, shift_date, shift_break_minutes, version, created_at, updated_at,
                       deleted_at, deleted_by, deleted_via) VALUES
    -- 데이(어제) — 연장 30분(끝난 뒤)과 근무 종료 질문(답함)이 있다.
    ('5c000000-0000-4000-8000-000000000201', 'a1000000-0000-4000-8000-000000000002', ENC«근무», T«-1 07:00», T«-1 15:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', 'ca000002-0000-4000-8000-000000000006', '5f000002-0000-4000-8000-000000000001', 'D', '데이', '#4C9AFF', D«-1», 30,
     0, T«-10 09:00», T«-10 09:00», NULL, NULL, NULL),
    -- 나이트(오늘 밤 → 내일 아침): 근무 날은 시작 날.
    ('5c000000-0000-4000-8000-000000000202', 'a1000000-0000-4000-8000-000000000002', ENC«근무», T«0 22:00», T«+1 07:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', 'ca000002-0000-4000-8000-000000000006', '5f000002-0000-4000-8000-000000000002', 'N', '나이트', NULL, D«0», 60,
     0, T«-10 09:00», T«-10 09:00», NULL, NULL, NULL),
    -- 시간대를 지운 근무: shift_type_id가 비고(SET NULL) 복사값만 남는다. 휴게는 알 수 없어 NULL(V20261101_0649 채우기 규칙).
    -- 재설계(설계 12절)는 이 값으로 지움 표시된 시간대 줄을 만들어 가리켜야 한다.
    ('5c000000-0000-4000-8000-000000000203', 'a1000000-0000-4000-8000-000000000002', ENC«근무», T«-3 15:00», T«-3 23:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', 'ca000002-0000-4000-8000-000000000006', NULL, 'E', '이브닝', '#FFAA00', D«-3», NULL,
     0, T«-12 09:00», T«-12 09:00», NULL, NULL, NULL),
    -- 지운 근무 — 0201과 같은 날 같은 시간대. 유니크(ux_schedules_shift_day)는 지운 근무를 빼므로 함께 있을 수 있다.
    ('5c000000-0000-4000-8000-000000000204', 'a1000000-0000-4000-8000-000000000002', ENC«근무», T«-1 07:00», T«-1 15:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', 'ca000002-0000-4000-8000-000000000006', '5f000002-0000-4000-8000-000000000001', 'D', '데이', '#4C9AFF', D«-1», 30,
     1, T«-11 09:00», T«-10 08:59», T«-10 08:59», 'a1000000-0000-4000-8000-000000000002', 'APP'),
    -- 데이(그제) — 근무 종료 질문을 보냈고 답이 없다.
    ('5c000000-0000-4000-8000-000000000205', 'a1000000-0000-4000-8000-000000000002', ENC«근무», T«-2 07:00», T«-2 15:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', 'ca000002-0000-4000-8000-000000000006', '5f000002-0000-4000-8000-000000000001', 'D', '데이', '#4C9AFF', D«-2», 30,
     0, T«-10 09:00», T«-10 09:00», NULL, NULL, NULL);
INSERT INTO shift_overtimes (schedule_id, user_id, minutes, side, note_enc, created_at, updated_at) VALUES
    ('5c000000-0000-4000-8000-000000000201', 'a1000000-0000-4000-8000-000000000002', 30, 'AFTER', ENC«인수인계», T«-1 15:40», T«-1 15:40»);
INSERT INTO shift_overtime_asks (schedule_id, user_id, asked_at, answer, answered_at) VALUES
    ('5c000000-0000-4000-8000-000000000201', 'a1000000-0000-4000-8000-000000000002', T«-1 15:30», 'AS_PLANNED', T«-1 15:40»),
    ('5c000000-0000-4000-8000-000000000205', 'a1000000-0000-4000-8000-000000000002', T«-2 15:00», NULL, NULL);

-- 탈퇴 유예 사람의 개인 일정 — 파기 때 진짜 지워지는 쪽(개인 일정)이다.
INSERT INTO schedules (id, user_id, title_enc, start_at, end_at, timezone, all_day, status, source, recurrence_rule, category_id, version, created_at, updated_at) VALUES
    ('5c000000-0000-4000-8000-000000000301', 'a1000000-0000-4000-8000-000000000008', ENC«유예 중 일정», T«+3 10:00», T«+3 11:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', 'ca000008-0000-4000-8000-000000000001', 0, T«-20 09:00», T«-20 09:00»);

-- ============================================================ 근무 규칙 틀·근무표(카페팀)
-- 규칙 JSON(RuleBookJson): 근무 셋(오픈 D·마감 E·야간 N), 포지션 둘, 짝 조건 하나(사용자 UUID가 FK 없이 JSON 안에 있다).
INSERT INTO roster_templates (id, team_id, name_enc, body, body_version, created_by, created_at, updated_at, deleted_at) VALUES
    ('7a000000-0000-4000-8000-000000000001', '7e000000-0000-4000-8000-000000000001', ENC«카페 기본», '{"version":1,
      "positions":[{"id":"barista","name":"바리스타","shortName":"바"},{"id":"cashier","name":"캐셔","shortName":"캐"}],
      "shifts":[{"id":"open","name":"오픈","code":"D","start":"07:00","end":"15:00","breakMinutes":60,"night":false,"color":null},
                {"id":"close","name":"마감","code":"E","start":"15:00","end":"23:00","breakMinutes":60,"night":false,"color":"#FF7700"},
                {"id":"night","name":"야간","code":"N","start":"22:00","end":"07:00","breakMinutes":60,"night":true,"color":null}],
      "demand":[{"shiftId":"open","positionId":"barista","weekday":1,"weekend":1},{"shiftId":"close","positionId":"cashier","weekday":1,"weekend":0},
                {"shiftId":"night","positionId":"barista","weekday":0,"weekend":0}],
      "holidayMode":"WEEKEND",
      "conditions":[{"type":"WEEKLY_MAX_DAYS","value":5,"hard":true},{"type":"MIN_REST_HOURS","value":11,"hard":true},{"type":"ONE_SHIFT_PER_DAY","value":null,"hard":true},
                    {"type":"EVEN_COUNTS","value":null,"hard":false},{"type":"MAX_OFF_WISHES","value":4,"hard":true},{"type":"MAX_UNAVAILABLE","value":null,"hard":true}],
      "pairs":[],
      "swap":{"enabled":true,"ownerApproval":true,"lockHours":24}}'::jsonb, 1, 'a1000000-0000-4000-8000-000000000001', T«-60 10:00», T«-60 10:00», NULL),
    -- 지운 틀(지움 표시) — 근무표가 아직 가리킨다(template_id는 SET NULL이지만 지움 표시는 행을 남긴다).
    ('7a000000-0000-4000-8000-000000000002', '7e000000-0000-4000-8000-000000000001', ENC«옛 틀», '{"version":1,
      "positions":[{"id":"barista","name":"바리스타","shortName":"바"}],
      "shifts":[{"id":"open","name":"오픈","code":"D","start":"07:00","end":"15:00","breakMinutes":60,"night":false,"color":null}],
      "demand":[{"shiftId":"open","positionId":"barista","weekday":1,"weekend":1}],
      "holidayMode":"WEEKEND","conditions":[],"pairs":[],"swap":{"enabled":false,"ownerApproval":true,"lockHours":24}}'::jsonb, 1,
     'a1000000-0000-4000-8000-000000000001', T«-90 10:00», T«-30 10:00», T«-30 10:00»);

-- 0f..01 직접 배정 근무표(게시됨): 기간 D-6~D+7. 게시 세 번(차수 1·2·3) + 다듬기 차수 4. 0f..02 신청 받는 중(D+10~D+23).
-- 0f..03 지운 근무표(지움 표시, 다듬기 중이었음). rules는 근무표마다 만들 때 틀에서 복사한 것이다.
INSERT INTO rosters (id, team_id, title_enc, start_date, end_date, mode, status, request_deadline, rules, rules_version, template_id, published_revision,
                     created_by, created_at, updated_at, deleted_at, timezone, location_enc, notes_enc, reminder_minutes, applied_reminder_minutes,
                     requests_due_notified_at)
SELECT r.id::uuid, '7e000000-0000-4000-8000-000000000001', r.title, r.start_date, r.end_date, r.mode, r.status, r.deadline, t.body, 1, t.id,
       r.published, 'a1000000-0000-4000-8000-000000000001', r.created_at, r.updated_at, r.deleted_at, 'Asia/Seoul', r.location, NULL,
       r.reminders, r.applied, NULL
  FROM (VALUES ('0f000000-0000-4000-8000-000000000001', ENC«11월 근무표», D«-6», D«+7», 'DIRECT', 'PUBLISHED', NULL::timestamptz, 3,
                T«-12 10:00», T«-1 09:00», NULL::timestamptz, ENC«카페 본점», '{60}'::int[], '{60}'::int[]),
               ('0f000000-0000-4000-8000-000000000002', ENC«12월 신청», D«+10», D«+23», 'REQUESTS', 'REQUESTING', T«+5 21:00», 0,
                T«-2 10:00», T«-2 10:00», NULL::timestamptz, NULL::bytea, '{}'::int[], NULL::int[]),
               ('0f000000-0000-4000-8000-000000000003', ENC«지운 근무표», D«+30», D«+43», 'DIRECT', 'EDITING', NULL::timestamptz, 0,
                T«-8 10:00», T«-4 10:00», T«-4 10:00», NULL::bytea, '{}'::int[], NULL::int[]))
       AS r(id, title, start_date, end_date, mode, status, deadline, published, created_at, updated_at, deleted_at, location, reminders, applied)
 CROSS JOIN roster_templates t
 WHERE t.id = '7a000000-0000-4000-8000-000000000001';

-- 근무할 멤버. 준호는 근무표에서 뺐고(REMOVED), 하은은 모임을 떠났다(TEAM_LEFT — team_members를 옮겨 적은 값).
INSERT INTO roster_members (roster_id, user_id, position_ids, weekly_max_days, joined, added_at, first_published_revision, left_at, left_reason) VALUES
    ('0f000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000001', '{barista,cashier}', NULL, 'START', T«-12 10:00», 1, NULL, NULL),
    ('0f000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000002', '{barista}', 5, 'START', T«-12 10:00», 1, NULL, NULL),
    ('0f000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000003', '{barista,cashier}', NULL, 'START', T«-12 10:00», 1, NULL, NULL),
    ('0f000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000004', '{barista}', NULL, 'START', T«-12 10:00», 1, T«-1 08:00», 'REMOVED'),
    ('0f000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000005', '{cashier}', NULL, 'START', T«-12 10:00», 1, T«-2 20:00», 'TEAM_LEFT'),
    -- 도윤은 나중에 더했고 아직 게시본에 칸이 없다(first_published_revision NULL — "처음 들어온 멤버" 알림 대상).
    ('0f000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000006', '{barista}', NULL, 'ADDED_LATER', T«-1 09:30», NULL, NULL, NULL),
    ('0f000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000001', '{barista,cashier}', NULL, 'START', T«-2 10:00», NULL, NULL, NULL),
    ('0f000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000002', '{barista}', NULL, 'START', T«-2 10:00», NULL, NULL, NULL),
    ('0f000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000003', '{cashier}', NULL, 'START', T«-2 10:00», NULL, NULL, NULL),
    ('0f000000-0000-4000-8000-000000000003', 'a1000000-0000-4000-8000-000000000001', '{barista}', NULL, 'START', T«-8 10:00», NULL, NULL, NULL);

-- ---- 근무표 일정(5c..05xx): 모임 일정 모양(대상 SELECTED·신청 꺼짐·성격 PLAIN·참여자 수정 끔) + roster_id. 근무 칸(shift_*)은 비어 있다.
-- 칸 ↔ 일정은 roster_assignments.schedule_id가 잇는다(차수마다 줄을 복사). 표시: [게시 3]=지금 게시본에 이어짐.
INSERT INTO schedules (id, user_id, title_enc, location_enc, start_at, end_at, timezone, all_day, status, source, recurrence_rule, team_id, team_audience,
                       team_apply_open, team_category_type, team_participants_can_edit, roster_id, version, created_at, updated_at,
                       deleted_at, deleted_by, deleted_via) VALUES
    -- A: 민지 D-5 오픈. 지난날 칸 — 다시 게시해도 일정을 건드리지 않고 이음만 유지(PublishRoster 예외 ①). [게시 1·2·3]
    ('5c000000-0000-4000-8000-000000000501', 'a1000000-0000-4000-8000-000000000002', ENC«오픈», ENC«카페 본점», T«-5 07:00», T«-5 15:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', '7e000000-0000-4000-8000-000000000001', 'SELECTED', FALSE, 'PLAIN', FALSE, '0f000000-0000-4000-8000-000000000001',
     1, T«-12 10:05», T«-12 10:05», NULL, NULL, NULL),
    -- B: 서연 D-3 오픈. 지난날에 바뀐 칸 — 차수 2부터 그 칸은 지수(일정 없음)이고, 이 일정은 차수 1의 옛 칸만 가리킨다(예외 ②). 살아 있다.
    ('5c000000-0000-4000-8000-000000000502', 'a1000000-0000-4000-8000-000000000003', ENC«오픈», ENC«카페 본점», T«-3 07:00», T«-3 15:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', '7e000000-0000-4000-8000-000000000001', 'SELECTED', FALSE, 'PLAIN', FALSE, '0f000000-0000-4000-8000-000000000001',
     1, T«-12 10:05», T«-12 10:05», NULL, NULL, NULL),
    -- C: 하은 D+2 마감 — 하은이 모임을 떠날 때 지워졌다(TEAM). 차수 1·2가 가리킨다.
    ('5c000000-0000-4000-8000-000000000503', 'a1000000-0000-4000-8000-000000000005', ENC«마감», ENC«카페 본점», T«+2 15:00», T«+2 23:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', '7e000000-0000-4000-8000-000000000001', 'SELECTED', FALSE, 'PLAIN', FALSE, '0f000000-0000-4000-8000-000000000001',
     2, T«-12 10:05», T«-2 20:00», T«-2 20:00», 'a1000000-0000-4000-8000-000000000005', 'TEAM'),
    -- D: 준호 D-1 야간(어제 22시 → 오늘 7시). 근무표에서 빠졌지만 이미 시작한 근무라 일정이 남는다(예외 ③). 차수 1·2만 가리킨다.
    ('5c000000-0000-4000-8000-000000000504', 'a1000000-0000-4000-8000-000000000004', ENC«야간», ENC«카페 본점», T«-1 22:00», T«0 07:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', '7e000000-0000-4000-8000-000000000001', 'SELECTED', FALSE, 'PLAIN', FALSE, '0f000000-0000-4000-8000-000000000001',
     1, T«-12 10:05», T«-12 10:05», NULL, NULL, NULL),
    -- E: 민지 D+1 오픈 — 근무 넘기기(5e..01)로 서연에게 갔다. 민지의 일정은 지워지고(ROSTER) 서연의 새 일정(H)이 생겼다.
    ('5c000000-0000-4000-8000-000000000505', 'a1000000-0000-4000-8000-000000000002', ENC«오픈», ENC«카페 본점», T«+1 07:00», T«+1 15:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', '7e000000-0000-4000-8000-000000000001', 'SELECTED', FALSE, 'PLAIN', FALSE, '0f000000-0000-4000-8000-000000000001',
     2, T«-12 10:05», T«-1 09:00», T«-1 09:00», 'a1000000-0000-4000-8000-000000000001', 'ROSTER'),
    -- F: 서연 D+3 마감 — 차수 2에서 빠져 지워졌다(ROSTER). 차수 1만 가리킨다.
    ('5c000000-0000-4000-8000-000000000506', 'a1000000-0000-4000-8000-000000000003', ENC«마감», ENC«카페 본점», T«+3 15:00», T«+3 23:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', '7e000000-0000-4000-8000-000000000001', 'SELECTED', FALSE, 'PLAIN', FALSE, '0f000000-0000-4000-8000-000000000001',
     1, T«-12 10:05», T«-4 10:00», T«-4 10:00», 'a1000000-0000-4000-8000-000000000001', 'ROSTER'),
    -- G: 서연 D+4 오픈(차수 2에서 새로). 열린 맞바꾸기(5e..02)의 FROM 칸. [게시 2·3]
    ('5c000000-0000-4000-8000-000000000507', 'a1000000-0000-4000-8000-000000000003', ENC«오픈», ENC«카페 본점», T«+4 07:00», T«+4 15:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', '7e000000-0000-4000-8000-000000000001', 'SELECTED', FALSE, 'PLAIN', FALSE, '0f000000-0000-4000-8000-000000000001',
     1, T«-4 10:00», T«-4 10:00», NULL, NULL, NULL),
    -- H: 서연 D+1 오픈(넘겨받은 칸, swap_id). 연장 예정 20분(서연)이 있다. 열린 대신할 사람 찾기(5e..03)의 FROM 칸. [게시 3]
    ('5c000000-0000-4000-8000-000000000508', 'a1000000-0000-4000-8000-000000000003', ENC«오픈», ENC«카페 본점», T«+1 07:00», T«+1 15:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', '7e000000-0000-4000-8000-000000000001', 'SELECTED', FALSE, 'PLAIN', FALSE, '0f000000-0000-4000-8000-000000000001',
     0, T«-1 09:00», T«-1 09:00», NULL, NULL, NULL),
    -- I: 민지 D+5 야간(차수 3에서 새로). 열린 맞바꾸기(5e..02)의 TO 칸. [게시 3]
    ('5c000000-0000-4000-8000-000000000509', 'a1000000-0000-4000-8000-000000000002', ENC«야간», ENC«카페 본점», T«+5 22:00», T«+6 07:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', '7e000000-0000-4000-8000-000000000001', 'SELECTED', FALSE, 'PLAIN', FALSE, '0f000000-0000-4000-8000-000000000001',
     0, T«-1 09:00», T«-1 09:00», NULL, NULL, NULL);
INSERT INTO schedule_reminders (id, schedule_id, minutes_before)
SELECT ('0b000000-0000-4000-8000-0000000005' || right(s.id::text, 2))::uuid, s.id, 60
  FROM schedules s WHERE s.roster_id = '0f000000-0000-4000-8000-000000000001' AND s.deleted_at IS NULL;
-- 근무표 일정의 수정 기록은 만듦 한 줄씩(CreateTeamSchedule.createShift가 남긴다).
INSERT INTO schedule_edit_history (id, schedule_id, editor_id, kind, changes_enc, created_at)
SELECT ('ed000000-0000-4000-8000-0000000005' || right(s.id::text, 2))::uuid, s.id, s.user_id, 'CREATED', ENC«[]», s.created_at
  FROM schedules s WHERE s.roster_id = '0f000000-0000-4000-8000-000000000001';
INSERT INTO shift_overtimes (schedule_id, user_id, minutes, side, note_enc, created_at, updated_at) VALUES
    ('5c000000-0000-4000-8000-000000000508', 'a1000000-0000-4000-8000-000000000003', 20, 'BEFORE', NULL, T«-1 12:00», T«-1 12:00»);
-- 지난 근무표 근무의 종료 질문(답 없음) — 근무표 근무도 이 표를 쓴다(user_id는 일정 주인의 복사, 설계 4-2).
INSERT INTO shift_overtime_asks (schedule_id, user_id, asked_at, answer, answered_at) VALUES
    ('5c000000-0000-4000-8000-000000000501', 'a1000000-0000-4000-8000-000000000002', T«-5 15:00», NULL, NULL);

-- ---- 바꾸기: 5e..01 적용된 넘기기(민지 D+1 오픈 → 서연), 5e..02 열린 맞바꾸기(서연 D+4 오픈 ↔ 민지 D+5 야간),
--      5e..03 열린 대신할 사람 찾기(서연 D+1 오픈 — 물은 사람 지수·준호, 준호는 거절), 5e..04 끝난 대신할 사람 찾기(마감 지남·모임장에게 알림).
INSERT INTO roster_swaps (id, roster_id, kind, requester_id, target_id, status, message_enc, deadline, owner_approval, forced, accepted_at,
                          decided_by, decided_at, applied_revision, draft_kept, closed_reason, created_at, updated_at, owner_alerted_at) VALUES
    ('5e000000-0000-4000-8000-000000000001', '0f000000-0000-4000-8000-000000000001', 'GIVE', 'a1000000-0000-4000-8000-000000000002',
     'a1000000-0000-4000-8000-000000000003', 'APPLIED', ENC«병원 예약이 있어요», T«0 07:00», TRUE, FALSE, T«-1 08:30»,
     'a1000000-0000-4000-8000-000000000001', T«-1 09:00», 3, FALSE, NULL, T«-2 20:00», T«-1 09:00», NULL),
    ('5e000000-0000-4000-8000-000000000002', '0f000000-0000-4000-8000-000000000001', 'SWAP', 'a1000000-0000-4000-8000-000000000003',
     'a1000000-0000-4000-8000-000000000002', 'PENDING_ACCEPT', ENC«바꿔 줄 수 있어요?», T«+3 07:00», TRUE, FALSE, NULL,
     NULL, NULL, NULL, FALSE, NULL, T«-1 10:00», T«-1 10:00», NULL),
    ('5e000000-0000-4000-8000-000000000003', '0f000000-0000-4000-8000-000000000001', 'OPEN_CALL', 'a1000000-0000-4000-8000-000000000003',
     NULL, 'PENDING_ACCEPT', NULL, T«0 07:00», TRUE, FALSE, NULL,
     NULL, NULL, NULL, FALSE, NULL, T«-1 11:00», T«-1 11:00», NULL),
    ('5e000000-0000-4000-8000-000000000004', '0f000000-0000-4000-8000-000000000001', 'OPEN_CALL', 'a1000000-0000-4000-8000-000000000002',
     NULL, 'EXPIRED', NULL, T«-6 07:00», TRUE, FALSE, NULL,
     NULL, NULL, NULL, FALSE, NULL, T«-8 11:00», T«-6 07:00», T«-6 07:01»);
-- 칸: is_open은 status의 복사(부분 유니크용, 설계 5-4에서 지움). 열린 요청끼리 같은 칸을 잡지 않는다.
INSERT INTO roster_swap_cells (swap_id, roster_id, side, user_id, work_date, shift_id, position_id, is_open) VALUES
    ('5e000000-0000-4000-8000-000000000001', '0f000000-0000-4000-8000-000000000001', 'FROM', 'a1000000-0000-4000-8000-000000000002', D«+1», 'open', 'barista', FALSE),
    ('5e000000-0000-4000-8000-000000000002', '0f000000-0000-4000-8000-000000000001', 'FROM', 'a1000000-0000-4000-8000-000000000003', D«+4», 'open', 'barista', TRUE),
    ('5e000000-0000-4000-8000-000000000002', '0f000000-0000-4000-8000-000000000001', 'TO', 'a1000000-0000-4000-8000-000000000002', D«+5», 'night', 'barista', TRUE),
    ('5e000000-0000-4000-8000-000000000003', '0f000000-0000-4000-8000-000000000001', 'FROM', 'a1000000-0000-4000-8000-000000000003', D«+1», 'open', 'barista', TRUE),
    ('5e000000-0000-4000-8000-000000000004', '0f000000-0000-4000-8000-000000000001', 'FROM', 'a1000000-0000-4000-8000-000000000002', D«-5», 'open', 'barista', FALSE);
INSERT INTO roster_swap_invitees (swap_id, user_id, answer, answered_at) VALUES
    ('5e000000-0000-4000-8000-000000000003', 'a1000000-0000-4000-8000-000000000001', 'NONE', NULL),
    ('5e000000-0000-4000-8000-000000000003', 'a1000000-0000-4000-8000-000000000004', 'DECLINED', T«-1 12:00»),
    ('5e000000-0000-4000-8000-000000000004', 'a1000000-0000-4000-8000-000000000001', 'DECLINED', T«-7 12:00»);
-- 바꾼 칸의 근무자에게 한 번 보낸 알림(같은 알림 두 번 금지).
INSERT INTO roster_swap_shift_alerts (roster_id, user_id, work_date, shift_id, alerted_at) VALUES
    ('0f000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000003', D«+1», 'open', T«-1 09:01»);

-- ---- 배정 칸(0a..RRNN — RR=차수). 게시본(1·2·3)은 일정을 잇고, 다듬기(4)는 잇지 않지만 swap_id는 옮겨 든다.
INSERT INTO roster_assignments (id, roster_id, revision, user_id, work_date, shift_id, position_id, origin, waived, forced, created_at, updated_at,
                                schedule_id, swap_id) VALUES
    -- 차수 1(D-12 게시, 계산 대안 cd..01을 고른 것에서 시작)
    ('0a000000-0000-4000-8000-000000000101', '0f000000-0000-4000-8000-000000000001', 1, 'a1000000-0000-4000-8000-000000000002', D«-5», 'open', 'barista', 'SOLVER', FALSE, FALSE,
     T«-12 10:00», T«-12 10:05», '5c000000-0000-4000-8000-000000000501', NULL),
    ('0a000000-0000-4000-8000-000000000102', '0f000000-0000-4000-8000-000000000001', 1, 'a1000000-0000-4000-8000-000000000003', D«-3», 'open', 'barista', 'SOLVER', FALSE, FALSE,
     T«-12 10:00», T«-12 10:05», '5c000000-0000-4000-8000-000000000502', NULL),
    ('0a000000-0000-4000-8000-000000000103', '0f000000-0000-4000-8000-000000000001', 1, 'a1000000-0000-4000-8000-000000000005', D«+2», 'close', 'cashier', 'SOLVER', FALSE, FALSE,
     T«-12 10:00», T«-12 10:05», '5c000000-0000-4000-8000-000000000503', NULL),
    ('0a000000-0000-4000-8000-000000000104', '0f000000-0000-4000-8000-000000000001', 1, 'a1000000-0000-4000-8000-000000000004', D«-1», 'night', 'barista', 'MANUAL', FALSE, FALSE,
     T«-12 10:00», T«-12 10:05», '5c000000-0000-4000-8000-000000000504', NULL),
    ('0a000000-0000-4000-8000-000000000105', '0f000000-0000-4000-8000-000000000001', 1, 'a1000000-0000-4000-8000-000000000002', D«+1», 'open', 'barista', 'SOLVER', FALSE, FALSE,
     T«-12 10:00», T«-12 10:05», '5c000000-0000-4000-8000-000000000505', NULL),
    ('0a000000-0000-4000-8000-000000000106', '0f000000-0000-4000-8000-000000000001', 1, 'a1000000-0000-4000-8000-000000000003', D«+3», 'close', 'cashier', 'SOLVER', FALSE, FALSE,
     T«-12 10:00», T«-12 10:05», '5c000000-0000-4000-8000-000000000506', NULL),
    -- 차수 2(D-4 다시 게시): D-3 칸이 지수로 바뀌었다(일정 없음 — 지난날의 바뀐 칸), 서연 D+3 빠짐, 서연 D+4 새로. 이번만 허용(waived) 칸 하나.
    ('0a000000-0000-4000-8000-000000000201', '0f000000-0000-4000-8000-000000000001', 2, 'a1000000-0000-4000-8000-000000000002', D«-5», 'open', 'barista', 'SOLVER', FALSE, FALSE,
     T«-4 10:00», T«-4 10:00», '5c000000-0000-4000-8000-000000000501', NULL),
    ('0a000000-0000-4000-8000-000000000202', '0f000000-0000-4000-8000-000000000001', 2, 'a1000000-0000-4000-8000-000000000001', D«-3», 'open', 'barista', 'MANUAL', FALSE, FALSE,
     T«-4 10:00», T«-4 10:00», NULL, NULL),
    ('0a000000-0000-4000-8000-000000000203', '0f000000-0000-4000-8000-000000000001', 2, 'a1000000-0000-4000-8000-000000000005', D«+2», 'close', 'cashier', 'SOLVER', FALSE, FALSE,
     T«-4 10:00», T«-4 10:00», '5c000000-0000-4000-8000-000000000503', NULL),
    ('0a000000-0000-4000-8000-000000000204', '0f000000-0000-4000-8000-000000000001', 2, 'a1000000-0000-4000-8000-000000000004', D«-1», 'night', 'barista', 'MANUAL', TRUE, FALSE,
     T«-4 10:00», T«-4 10:00», '5c000000-0000-4000-8000-000000000504', NULL),
    ('0a000000-0000-4000-8000-000000000205', '0f000000-0000-4000-8000-000000000001', 2, 'a1000000-0000-4000-8000-000000000002', D«+1», 'open', 'barista', 'SOLVER', FALSE, FALSE,
     T«-4 10:00», T«-4 10:00», '5c000000-0000-4000-8000-000000000505', NULL),
    ('0a000000-0000-4000-8000-000000000206', '0f000000-0000-4000-8000-000000000001', 2, 'a1000000-0000-4000-8000-000000000003', D«+4», 'open', 'barista', 'MANUAL', FALSE, FALSE,
     T«-4 10:00», T«-4 10:00», '5c000000-0000-4000-8000-000000000507', NULL),
    -- 차수 3(D-1, 넘기기 적용 + 멤버 변화): 준호 칸 빠짐(일정 504는 남음), 하은 칸 빠짐(일정 503은 TEAM으로 지움), 넘겨받은 서연 D+1(swap_id),
    -- 민지 D+5 야간 새로(조건 무시 forced).
    ('0a000000-0000-4000-8000-000000000301', '0f000000-0000-4000-8000-000000000001', 3, 'a1000000-0000-4000-8000-000000000002', D«-5», 'open', 'barista', 'SOLVER', FALSE, FALSE,
     T«-1 09:00», T«-1 09:00», '5c000000-0000-4000-8000-000000000501', NULL),
    ('0a000000-0000-4000-8000-000000000302', '0f000000-0000-4000-8000-000000000001', 3, 'a1000000-0000-4000-8000-000000000001', D«-3», 'open', 'barista', 'MANUAL', FALSE, FALSE,
     T«-1 09:00», T«-1 09:00», NULL, NULL),
    ('0a000000-0000-4000-8000-000000000303', '0f000000-0000-4000-8000-000000000001', 3, 'a1000000-0000-4000-8000-000000000003', D«+1», 'open', 'barista', 'MANUAL', FALSE, FALSE,
     T«-1 09:00», T«-1 09:00», '5c000000-0000-4000-8000-000000000508', '5e000000-0000-4000-8000-000000000001'),
    ('0a000000-0000-4000-8000-000000000304', '0f000000-0000-4000-8000-000000000001', 3, 'a1000000-0000-4000-8000-000000000003', D«+4», 'open', 'barista', 'MANUAL', FALSE, FALSE,
     T«-1 09:00», T«-1 09:00», '5c000000-0000-4000-8000-000000000507', NULL),
    ('0a000000-0000-4000-8000-000000000305', '0f000000-0000-4000-8000-000000000001', 3, 'a1000000-0000-4000-8000-000000000002', D«+5», 'night', 'barista', 'MANUAL', FALSE, TRUE,
     T«-1 09:00», T«-1 09:00», '5c000000-0000-4000-8000-000000000509', NULL),
    -- 차수 4(다듬기): 게시본 복사 + 빈 칸 채우기(cd..02)로 들어간 지수 D+6 오픈(SOLVER). 바뀐 칸 표시(swap_id)를 그대로 든다.
    ('0a000000-0000-4000-8000-000000000401', '0f000000-0000-4000-8000-000000000001', 4, 'a1000000-0000-4000-8000-000000000002', D«-5», 'open', 'barista', 'SOLVER', FALSE, FALSE,
     T«-1 09:00», T«-1 09:00», NULL, NULL),
    ('0a000000-0000-4000-8000-000000000402', '0f000000-0000-4000-8000-000000000001', 4, 'a1000000-0000-4000-8000-000000000001', D«-3», 'open', 'barista', 'MANUAL', FALSE, FALSE,
     T«-1 09:00», T«-1 09:00», NULL, NULL),
    ('0a000000-0000-4000-8000-000000000403', '0f000000-0000-4000-8000-000000000001', 4, 'a1000000-0000-4000-8000-000000000003', D«+1», 'open', 'barista', 'MANUAL', FALSE, FALSE,
     T«-1 09:00», T«-1 09:00», NULL, '5e000000-0000-4000-8000-000000000001'),
    ('0a000000-0000-4000-8000-000000000404', '0f000000-0000-4000-8000-000000000001', 4, 'a1000000-0000-4000-8000-000000000003', D«+4», 'open', 'barista', 'MANUAL', FALSE, FALSE,
     T«-1 09:00», T«-1 09:00», NULL, NULL),
    ('0a000000-0000-4000-8000-000000000405', '0f000000-0000-4000-8000-000000000001', 4, 'a1000000-0000-4000-8000-000000000002', D«+5», 'night', 'barista', 'MANUAL', FALSE, TRUE,
     T«-1 09:00», T«-1 09:00», NULL, NULL),
    ('0a000000-0000-4000-8000-000000000406', '0f000000-0000-4000-8000-000000000001', 4, 'a1000000-0000-4000-8000-000000000001', D«+6», 'open', 'barista', 'SOLVER', FALSE, FALSE,
     T«-1 09:20», T«-1 09:20», NULL, NULL),
    -- 지운 근무표(0f..03)의 다듬기 칸 — 지움 표시된 근무표에도 칸이 남는다.
    ('0a000000-0000-4000-8000-000000000901', '0f000000-0000-4000-8000-000000000003', 1, 'a1000000-0000-4000-8000-000000000001', D«+30», 'open', 'barista', 'MANUAL', FALSE, FALSE,
     T«-8 10:10», T«-8 10:10», NULL, NULL);

-- 특정 날 인원(날별 덮어쓰기): D+6 오픈 바리스타 2명, D+7 마감은 0(그날 그 칸 없음), 포지션 없는 줄 하나.
INSERT INTO roster_day_demands (roster_id, work_date, shift_id, position_id, count) VALUES
    ('0f000000-0000-4000-8000-000000000001', D«+6», 'open', 'barista', 2),
    ('0f000000-0000-4000-8000-000000000001', D«+7», 'close', 'cashier', 0),
    ('0f000000-0000-4000-8000-000000000001', D«+7», 'night', NULL, 1);

-- 부탁(모임장이 멤버에게 다듬기 칸을 물음): 민지 D+6 마감 대기, 지수 자신이 수락한 D+6 오픈(결과 칸에 ask_id를 남기지 않는다).
INSERT INTO roster_asks (id, roster_id, user_id, work_date, shift_id, position_id, status, asked_by, created_at, responded_at) VALUES
    ('a5000000-0000-4000-8000-000000000001', '0f000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000002', D«+6», 'close', 'cashier', 'PENDING',
     'a1000000-0000-4000-8000-000000000001', T«-1 09:30», NULL),
    ('a5000000-0000-4000-8000-000000000002', '0f000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000003', D«+7», 'open', 'barista', 'DECLINED',
     'a1000000-0000-4000-8000-000000000001', T«-1 09:31», T«-1 10:00»);

-- 계산: 50..01 처음부터 짜기(FULL, 대안 둘 중 cd..01을 고름 — 고르지 않은 대안은 게시 때 지워져 없다),
--       50..02 빈 칸만 채우기(FILL, cd..02를 적용 — previous_assignments가 되돌리기용 다듬기 사진, applied_hash가 그때의 다듬기 지문).
INSERT INTO roster_solve_runs (id, roster_id, kind, status, outcome, triggered_by, requested_by, keep_manual, allow_short_cells, relax_type, relax_value,
                               seed_offset, time_limit_seconds, input_hash, draft_hash, conflict, shortages, feasible, elapsed_ms, failure, attempts,
                               lease_until, created_at, queued_at, started_at, finished_at) VALUES
    ('50000000-0000-4000-8000-000000000001', '0f000000-0000-4000-8000-000000000001', 'FULL', 'DONE', 'FOUND', 'OWNER', 'a1000000-0000-4000-8000-000000000001',
     FALSE, FALSE, NULL, NULL, 0, 30, NULL, NULL, NULL, NULL, TRUE, 4200, NULL, 1, NULL, T«-12 09:00», T«-12 09:00», T«-12 09:00», T«-12 09:01»),
    ('50000000-0000-4000-8000-000000000002', '0f000000-0000-4000-8000-000000000001', 'FILL', 'DONE', 'FOUND', 'OWNER', 'a1000000-0000-4000-8000-000000000001',
     TRUE, FALSE, NULL, NULL, 0, 10, repeat('a', 64), repeat('b', 64), NULL, NULL, TRUE, 900, NULL, 1, NULL, T«-1 09:15», T«-1 09:15», T«-1 09:15», T«-1 09:16»);
INSERT INTO roster_candidates (id, run_id, roster_id, rank, candidate_character, scores, assignments, created_at, chosen_at, applied_at, previous_assignments,
                               applied_hash, undone_at) VALUES
    ('cd000000-0000-4000-8000-000000000001', '50000000-0000-4000-8000-000000000001', '0f000000-0000-4000-8000-000000000001', 1, 'BALANCED',
     '{"requestsMetPercent":100,"countSpread":1,"weekendSpread":0,"maxConsecutive":2,"violations":0}'::jsonb,
     ('[{"userId":"a1000000-0000-4000-8000-000000000002","date":"' || D«-5» || '","shiftId":"open","positionId":"barista"},'
      || '{"userId":"a1000000-0000-4000-8000-000000000003","date":"' || D«-3» || '","shiftId":"open","positionId":"barista"},'
      || '{"userId":"a1000000-0000-4000-8000-000000000005","date":"' || D«+2» || '","shiftId":"close","positionId":"cashier"},'
      || '{"userId":"a1000000-0000-4000-8000-000000000002","date":"' || D«+1» || '","shiftId":"open","positionId":"barista"},'
      || '{"userId":"a1000000-0000-4000-8000-000000000003","date":"' || D«+3» || '","shiftId":"close","positionId":"cashier"}]')::jsonb,
     T«-12 09:01», T«-12 09:30», NULL, NULL, NULL, NULL),
    ('cd000000-0000-4000-8000-000000000002', '50000000-0000-4000-8000-000000000002', '0f000000-0000-4000-8000-000000000001', 1, NULL,
     '{"requestsMetPercent":100,"countSpread":1,"weekendSpread":0,"maxConsecutive":1,"violations":0}'::jsonb,
     ('[{"userId":"a1000000-0000-4000-8000-000000000001","date":"' || D«+6» || '","shiftId":"open","positionId":"barista"}]')::jsonb,
     T«-1 09:16», T«-1 09:20», T«-1 09:20»,
     ('[{"userId":"a1000000-0000-4000-8000-000000000002","date":"' || D«-5» || '","shiftId":"open","positionId":"barista","origin":"SOLVER","waived":false,"forced":false},'
      || '{"userId":"a1000000-0000-4000-8000-000000000001","date":"' || D«-3» || '","shiftId":"open","positionId":"barista","origin":"MANUAL","waived":false,"forced":false},'
      || '{"userId":"a1000000-0000-4000-8000-000000000003","date":"' || D«+1» || '","shiftId":"open","positionId":"barista","origin":"MANUAL","waived":false,"forced":false},'
      || '{"userId":"a1000000-0000-4000-8000-000000000003","date":"' || D«+4» || '","shiftId":"open","positionId":"barista","origin":"MANUAL","waived":false,"forced":false},'
      || '{"userId":"a1000000-0000-4000-8000-000000000002","date":"' || D«+5» || '","shiftId":"night","positionId":"barista","origin":"MANUAL","waived":false,"forced":true}]')::jsonb,
     repeat('c', 64), NULL);

-- 신청(0f..02, 받는 중): 민지는 두 번 보냈다 — 앞 줄은 deleted_at으로 남고(읽는 기능 없음, 설계 5-4) 지금 줄 둘. 서연은 안 보냈고 알림을 한 번 받았다.
INSERT INTO roster_requests (roster_id, user_id, desired_shift_count, note_enc, submitted_at) VALUES
    ('0f000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000002', 6, ENC«주말은 쉬고 싶어요», T«-1 20:00»);
INSERT INTO roster_request_days (id, roster_id, user_id, work_date, kind, shift_id, created_at, deleted_at) VALUES
    ('4d000000-0000-4000-8000-000000000001', '0f000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000002', D«+12», 'OFF_WISH', NULL, T«-2 20:00», T«-1 20:00»),
    ('4d000000-0000-4000-8000-000000000002', '0f000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000002', D«+13», 'UNAVAILABLE', NULL, T«-1 20:00», NULL),
    ('4d000000-0000-4000-8000-000000000003', '0f000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000002', D«+14», 'SHIFT_WISH', 'night', T«-1 20:00», NULL);
INSERT INTO roster_request_reminders (roster_id, user_id, remind_date, reminded_at) VALUES
    ('0f000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000003', D«-1», T«-1 10:00»);

-- ============================================================ 모임 일정(5c..04xx)
INSERT INTO schedules (id, user_id, title_enc, location_enc, start_at, end_at, timezone, all_day, status, source, interpretation_id, recurrence_rule,
                       recurrence_end_at, recurrence_weekdays, team_id, team_audience, team_apply_open, team_category_type, team_participants_can_edit,
                       team_handed_over_at, team_hidden_at, source_platform, source_channel_name, source_external_message_id, source_room_id,
                       version, created_at, updated_at, updated_by, content_updated_at) VALUES
    -- 월례회의: 모두 대상·신청 받음·매달·참여자 수정 켬. 떠난 하은이 만들었고 민지가 넘겨받았다(team_handed_over_at, 주인 = 민지).
    ('5c000000-0000-4000-8000-000000000401', 'a1000000-0000-4000-8000-000000000002', ENC«월례회의», ENC«카페 2층», T«-20 19:00», T«-20 20:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', NULL, 'MONTHLY', NULL, NULL, '7e000000-0000-4000-8000-000000000001', 'ALL', TRUE, 'PLAIN', TRUE,
     T«-2 20:00», NULL, NULL, NULL, NULL, NULL, 2, T«-50 10:00», T«-2 20:00», 'a1000000-0000-4000-8000-000000000003', T«-5 10:00»),
    -- 워크숍: 고른 멤버만(초대 요청)·신청 받음·참여자 수정 끔.
    ('5c000000-0000-4000-8000-000000000402', 'a1000000-0000-4000-8000-000000000001', ENC«바리스타 워크숍», NULL, T«+8 14:00», T«+8 17:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', NULL, 'NONE', NULL, NULL, '7e000000-0000-4000-8000-000000000001', 'SELECTED', TRUE, 'PLAIN', FALSE,
     NULL, NULL, NULL, NULL, NULL, NULL, 0, T«-3 10:00», T«-3 10:00», NULL, NULL),
    -- 메신저 방에서 온 모임 일정(source AI·해석·방). 재설계의 hasFromRoom(LOWER(room_id), platform) 색인 대상.
    ('5c000000-0000-4000-8000-000000000403', 'a1000000-0000-4000-8000-000000000001', ENC«카페팀 회식», NULL, T«+6 19:00», T«+6 21:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'AI', '1a000000-0000-4000-8000-000000000002', 'NONE', NULL, NULL, '7e000000-0000-4000-8000-000000000001', 'ALL', TRUE, 'PLAIN', FALSE,
     NULL, NULL, 'discord', '카페팀 공지', 'msg-1001', 'ROOM-CAFE', 0, T«-5 12:01», T«-5 12:01», NULL, NULL),
    -- 투표로 정한 일정(9a..02가 가리킨다).
    ('5c000000-0000-4000-8000-000000000404', 'a1000000-0000-4000-8000-000000000001', ENC«송년회», NULL, T«+20 18:00», T«+20 21:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', NULL, 'NONE', NULL, NULL, '7e000000-0000-4000-8000-000000000001', 'ALL', TRUE, 'PLAIN', FALSE,
     NULL, NULL, NULL, NULL, NULL, NULL, 0, T«-2 22:00», T«-2 22:00», NULL, NULL),
    -- 모임 할 일(성격 TODO, 단계 하나) — 모임 일정의 성격은 종류가 아니라 team_category_type이 정한다(category·color 없음).
    ('5c000000-0000-4000-8000-000000000405', 'a1000000-0000-4000-8000-000000000001', ENC«재고 정리», NULL, T«+2 00:00», T«+3 00:00», 'Asia/Seoul', TRUE,
     'ACTIVE', 'MANUAL', NULL, 'NONE', NULL, NULL, '7e000000-0000-4000-8000-000000000001', 'ALL', TRUE, 'TODO', TRUE,
     NULL, NULL, NULL, NULL, NULL, NULL, 0, T«-1 10:00», T«-1 10:00», NULL, NULL);
INSERT INTO schedules (id, user_id, title_enc, start_at, end_at, timezone, all_day, status, source, recurrence_rule, team_id, team_audience,
                       team_apply_open, team_category_type, team_participants_can_edit, team_hidden_at, version, created_at, updated_at,
                       deleted_at, deleted_by, deleted_via, deleted_team_id, roster_id) VALUES
    -- 카페팀의 지운 모임 일정(앱에서).
    ('5c000000-0000-4000-8000-000000000406', 'a1000000-0000-4000-8000-000000000001', ENC«취소된 청소», T«+1 20:00», T«+1 21:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', '7e000000-0000-4000-8000-000000000001', 'ALL', TRUE, 'PLAIN', FALSE, NULL, 1, T«-4 10:00», T«-1 10:00»,
     T«-1 10:00», 'a1000000-0000-4000-8000-000000000001', 'APP', NULL, NULL),
    -- 끝난 독서모임의 지난 일정.
    ('5c000000-0000-4000-8000-000000000411', 'a1000000-0000-4000-8000-000000000006', ENC«마지막 독서», T«-12 19:00», T«-12 21:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', '7e000000-0000-4000-8000-000000000002', 'ALL', TRUE, 'PLAIN', FALSE, NULL, 0, T«-30 10:00», T«-30 10:00»,
     NULL, NULL, NULL, NULL, NULL),
    -- 삭제 대기 등산모임의 앞으로 일정.
    ('5c000000-0000-4000-8000-000000000421', 'a1000000-0000-4000-8000-000000000006', ENC«북한산», T«+9 08:00», T«+9 15:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', '7e000000-0000-4000-8000-000000000003', 'ALL', TRUE, 'PLAIN', FALSE, NULL, 0, T«-20 10:00», T«-20 10:00»,
     NULL, NULL, NULL, NULL, NULL),
    -- 운영자가 숨긴 모임의 일정 — 숨길 때 일정마다 team_hidden_at을 찍었다(HideTeamSchedules). 재설계는 teams 상태 조인으로.
    ('5c000000-0000-4000-8000-000000000431', 'a1000000-0000-4000-8000-000000000003', ENC«숨긴 모임 모임», T«+4 18:00», T«+4 19:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', '7e000000-0000-4000-8000-000000000004', 'ALL', TRUE, 'PLAIN', FALSE, T«-3 10:00», 0, T«-10 10:00», T«-3 10:00»,
     NULL, NULL, NULL, NULL, NULL),
    -- 숨김 + 삭제 대기 모임의 일정.
    ('5c000000-0000-4000-8000-000000000441', 'a1000000-0000-4000-8000-000000000006', ENC«정리 안 되는 모임 일정», T«+5 18:00», T«+5 19:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', '7e000000-0000-4000-8000-000000000005', 'ALL', TRUE, 'PLAIN', FALSE, T«-8 10:00», 0, T«-20 10:00», T«-8 10:00»,
     NULL, NULL, NULL, NULL, NULL),
    -- 완전 삭제된 모임(7e..06, teams 행 없음)의 일정 — 트리거 mark_team_schedules_deleted가 남긴 모양 그대로: team_id NULL(FK SET NULL),
    -- deleted_team_id만, 모임 칸(audience 등)은 남음. 재설계는 이 id로 묘비 teams 줄을 만든다(설계 12절).
    ('5c000000-0000-4000-8000-000000000451', 'a1000000-0000-4000-8000-000000000001', ENC«사라진 모임 일정», T«-15 19:00», T«-15 20:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', NULL, 'ALL', TRUE, 'PLAIN', FALSE, NULL, 2, T«-40 10:00», T«-7 03:00»,
     T«-7 03:00», NULL, 'TEAM_DELETED', '7e000000-0000-4000-8000-000000000006', NULL),
    -- 완전 삭제된 모임의 근무표 근무 — 근무표 행은 CASCADE로 사라졌고 roster_id만 매달려 있다(FK 없음).
    ('5c000000-0000-4000-8000-000000000452', 'a1000000-0000-4000-8000-000000000002', ENC«오픈», T«-16 07:00», T«-16 15:00», 'Asia/Seoul', FALSE,
     'ACTIVE', 'MANUAL', 'NONE', NULL, 'SELECTED', FALSE, 'PLAIN', FALSE, NULL, 2, T«-30 10:00», T«-7 03:00»,
     T«-7 03:00», NULL, 'TEAM_DELETED', '7e000000-0000-4000-8000-000000000006', '0f000000-0000-4000-8000-000000000009');

INSERT INTO schedule_edit_history (id, schedule_id, editor_id, kind, changes_enc, created_at) VALUES
    ('ed000000-0000-4000-8000-000000000401', '5c000000-0000-4000-8000-000000000401', 'a1000000-0000-4000-8000-000000000005', 'CREATED', ENC«[]», T«-50 10:00»),
    ('ed000000-0000-4000-8000-000000000402', '5c000000-0000-4000-8000-000000000401', 'a1000000-0000-4000-8000-000000000003', 'EDITED',
     ENC«[{"field":"LOCATION","before":{"location":"카페 1층"},"after":{"location":"카페 2층"}}]», T«-5 10:00»),
    ('ed000000-0000-4000-8000-000000000403', '5c000000-0000-4000-8000-000000000402', 'a1000000-0000-4000-8000-000000000001', 'CREATED', ENC«[]», T«-3 10:00»),
    ('ed000000-0000-4000-8000-000000000404', '5c000000-0000-4000-8000-000000000403', 'a1000000-0000-4000-8000-000000000001', 'CREATED', ENC«[]», T«-5 12:01»),
    ('ed000000-0000-4000-8000-000000000405', '5c000000-0000-4000-8000-000000000404', 'a1000000-0000-4000-8000-000000000001', 'CREATED', ENC«[]», T«-2 22:00»),
    ('ed000000-0000-4000-8000-000000000406', '5c000000-0000-4000-8000-000000000405', 'a1000000-0000-4000-8000-000000000001', 'CREATED', ENC«[]», T«-1 10:00»);
INSERT INTO schedule_steps (id, schedule_id, sort_order, done_at, title_enc) VALUES
    ('57000000-0000-4000-8000-000000000041', '5c000000-0000-4000-8000-000000000405', 0, NULL, ENC«원두 세기»);

-- 참여자(편집으로 적고 권한은 participants_can_edit로 깎는다). 월례회의: 지수·서연 참여. 워크숍: 서연이 초대를 받아들였다.
-- 회식: 서연. 송년회: 민지·서연. 사라진 모임 일정에도 지수의 줄이 남았다.
INSERT INTO schedule_members (schedule_id, user_id, role, category_id, joined_via, joined_at, hidden_fields) VALUES
    ('5c000000-0000-4000-8000-000000000401', 'a1000000-0000-4000-8000-000000000001', 'EDITOR', NULL, NULL, T«-49 10:00», NULL),
    ('5c000000-0000-4000-8000-000000000401', 'a1000000-0000-4000-8000-000000000003', 'EDITOR', NULL, NULL, T«-49 11:00», NULL),
    ('5c000000-0000-4000-8000-000000000402', 'a1000000-0000-4000-8000-000000000003', 'EDITOR', NULL, NULL, T«-2 10:00», NULL),
    ('5c000000-0000-4000-8000-000000000403', 'a1000000-0000-4000-8000-000000000003', 'EDITOR', NULL, NULL, T«-4 10:00», NULL),
    ('5c000000-0000-4000-8000-000000000404', 'a1000000-0000-4000-8000-000000000002', 'EDITOR', NULL, NULL, T«-2 22:00», NULL),
    ('5c000000-0000-4000-8000-000000000404', 'a1000000-0000-4000-8000-000000000003', 'EDITOR', NULL, NULL, T«-2 22:00», NULL),
    ('5c000000-0000-4000-8000-000000000451', 'a1000000-0000-4000-8000-000000000003', 'EDITOR', NULL, NULL, T«-39 10:00», NULL);
-- 모임 챌린지(성격 CHALLENGE, 매일): 민지가 만들고 서연이 참여. 체크는 사람마다, 서연은 D-1 회차를 빠졌다(빠진 날은 완료 계산에서
-- 빠진다 — TogetherChallenges.participants). 둘 다 한 D-2는 완료로 적혀 있다.
INSERT INTO schedules (id, user_id, title_enc, start_at, end_at, timezone, all_day, status, source, recurrence_rule, recurrence_end_at,
                       team_id, team_audience, team_apply_open, team_category_type, team_participants_can_edit, version, created_at, updated_at) VALUES
    ('5c000000-0000-4000-8000-000000000407', 'a1000000-0000-4000-8000-000000000002', ENC«아침 스트레칭», T«-4 00:00», T«-3 00:00», 'Asia/Seoul', TRUE,
     'ACTIVE', 'MANUAL', 'DAILY', T«+10 00:00», '7e000000-0000-4000-8000-000000000001', 'ALL', TRUE, 'CHALLENGE', FALSE, 0, T«-5 10:00», T«-5 10:00»);
INSERT INTO schedule_edit_history (id, schedule_id, editor_id, kind, changes_enc, created_at) VALUES
    ('ed000000-0000-4000-8000-000000000407', '5c000000-0000-4000-8000-000000000407', 'a1000000-0000-4000-8000-000000000002', 'CREATED', ENC«[]», T«-5 10:00»);
INSERT INTO schedule_members (schedule_id, user_id, role, category_id, joined_via, joined_at, hidden_fields) VALUES
    ('5c000000-0000-4000-8000-000000000407', 'a1000000-0000-4000-8000-000000000003', 'EDITOR', NULL, NULL, T«-5 11:00», NULL);
INSERT INTO schedule_member_periods (schedule_id, user_id, started_at, ended_at) VALUES
    ('5c000000-0000-4000-8000-000000000407', 'a1000000-0000-4000-8000-000000000003', T«-5 11:00», NULL);
INSERT INTO schedule_member_checks (schedule_id, occurred_on, user_id, checked_at) VALUES
    ('5c000000-0000-4000-8000-000000000407', D«-2», 'a1000000-0000-4000-8000-000000000002', T«-2 07:00»),
    ('5c000000-0000-4000-8000-000000000407', D«-2», 'a1000000-0000-4000-8000-000000000003', T«-2 07:30»),
    ('5c000000-0000-4000-8000-000000000407', D«-1», 'a1000000-0000-4000-8000-000000000002', T«-1 07:00»);
INSERT INTO schedule_completions (schedule_id, occurred_on, completed_at) VALUES
    ('5c000000-0000-4000-8000-000000000407', D«-2», T«-2 07:30»);
INSERT INTO schedule_member_skips (schedule_id, user_id, occurrence_date) VALUES
    ('5c000000-0000-4000-8000-000000000407', 'a1000000-0000-4000-8000-000000000003', D«-1»);
-- 회차 빠짐: 지수가 월례회의 다음 회차(D+10 근처)를 빠진다.
INSERT INTO schedule_member_skips (schedule_id, user_id, occurrence_date) VALUES
    ('5c000000-0000-4000-8000-000000000401', 'a1000000-0000-4000-8000-000000000001', D«+10»);
-- 초대·신청·다시 묻기. 워크숍: 서연 초대 수락, 준호 초대 대기, 도윤 초대 거절, 민지 신청 대기. 월례회의: 서연에게 다음 회차 다시 묻기 대기.
INSERT INTO team_schedule_requests (id, schedule_id, user_id, kind, occurrence_date, status, created_at, decided_at, decided_by) VALUES
    ('3e000000-0000-4000-8000-000000000001', '5c000000-0000-4000-8000-000000000402', 'a1000000-0000-4000-8000-000000000003', 'INVITE', NULL, 'ACCEPTED',
     T«-3 10:00», T«-2 10:00», 'a1000000-0000-4000-8000-000000000003'),
    ('3e000000-0000-4000-8000-000000000002', '5c000000-0000-4000-8000-000000000402', 'a1000000-0000-4000-8000-000000000004', 'INVITE', NULL, 'PENDING',
     T«-3 10:00», NULL, NULL),
    ('3e000000-0000-4000-8000-000000000003', '5c000000-0000-4000-8000-000000000402', 'a1000000-0000-4000-8000-000000000006', 'INVITE', NULL, 'DECLINED',
     T«-3 10:00», T«-2 12:00», 'a1000000-0000-4000-8000-000000000006'),
    ('3e000000-0000-4000-8000-000000000004', '5c000000-0000-4000-8000-000000000402', 'a1000000-0000-4000-8000-000000000002', 'APPLY', NULL, 'PENDING',
     T«-1 15:00», NULL, NULL),
    ('3e000000-0000-4000-8000-000000000005', '5c000000-0000-4000-8000-000000000401', 'a1000000-0000-4000-8000-000000000003', 'RECONFIRM', D«+10», 'PENDING',
     T«-1 09:00», NULL, NULL);
-- 관심 없음(준호 → 회식).
INSERT INTO team_schedule_dismissals (schedule_id, user_id, dismissed_at) VALUES
    ('5c000000-0000-4000-8000-000000000403', 'a1000000-0000-4000-8000-000000000004', T«-4 12:00»);

-- ============================================================ 시간 투표(카페팀)
-- 9a..01 받는 중(시간 단위, 날짜 둘). 9a..02 정함(송년회 5c..0404). 9a..03 등산모임에서 취소됨(다른 투표로 바뀜).
INSERT INTO team_time_polls (id, team_id, created_by, title_enc, category_type, audience, apply_open, unit, date_mode, range_start, range_end,
                             window_start, window_end, duration_minutes, duration_days, timezone, deadline_at, location_enc, notes_enc, status,
                             close_reason, closed_at, schedule_id, decided_at, reminded_at, nudged_at, created_at, updated_at) VALUES
    ('9a000000-0000-4000-8000-000000000001', '7e000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000001', ENC«스터디 시간», 'PLAIN', 'ALL', TRUE,
     'TIME', 'DATES', NULL, NULL, '18:00', '22:00', 60, NULL, 'Asia/Seoul', T«+3 21:00», NULL, NULL, 'OPEN', NULL, NULL, NULL, NULL, NULL, NULL,
     T«-1 09:00», T«-1 09:00»),
    ('9a000000-0000-4000-8000-000000000002', '7e000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000001', ENC«송년회 날», 'PLAIN', 'ALL', TRUE,
     'DAY', 'RANGE', D«+18», D«+22», NULL, NULL, NULL, 1, 'Asia/Seoul', T«-2 21:00», NULL, ENC«장소는 나중에», 'DECIDED', 'ALL_ANSWERED', T«-2 21:30»,
     '5c000000-0000-4000-8000-000000000404', T«-2 22:00», T«-3 21:00», NULL, T«-6 09:00», T«-2 22:00»),
    ('9a000000-0000-4000-8000-000000000003', '7e000000-0000-4000-8000-000000000003', 'a1000000-0000-4000-8000-000000000006', ENC«등산 날», 'PLAIN', 'ALL', TRUE,
     'DAY', 'DATES', NULL, NULL, NULL, NULL, NULL, 1, 'Asia/Seoul', T«+1 21:00», NULL, NULL, 'CANCELED', 'REPLACED', T«-3 10:00», NULL, NULL, NULL, NULL,
     T«-5 09:00», T«-3 10:00»);
INSERT INTO team_time_poll_dates (poll_id, day) VALUES
    ('9a000000-0000-4000-8000-000000000001', D«+5»), ('9a000000-0000-4000-8000-000000000001', D«+6»),
    ('9a000000-0000-4000-8000-000000000003', D«+9»);
-- 응답: 9a..01 지수(만든 사람·답함) 민지(답함) 서연(대기) 준호(없음). 9a..02는 모두 답함. 떠난 하은의 줄은 지금 진짜 지워져 없다.
INSERT INTO team_time_poll_members (poll_id, user_id, joined_via, answer, answered_at) VALUES
    ('9a000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000001', 'CREATED', 'AVAILABLE', T«-1 09:00»),
    ('9a000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000002', 'ASKED', 'AVAILABLE', T«-1 12:00»),
    ('9a000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000003', 'ASKED', 'PENDING', NULL),
    ('9a000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000004', 'ASKED', 'NONE', T«-1 13:00»),
    ('9a000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000006', 'JOINED_TEAM', 'PENDING', NULL),
    ('9a000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000001', 'CREATED', 'AVAILABLE', T«-6 09:00»),
    ('9a000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000002', 'ASKED', 'AVAILABLE', T«-4 09:00»),
    ('9a000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000003', 'ASKED', 'AVAILABLE', T«-3 09:00»),
    ('9a000000-0000-4000-8000-000000000003', 'a1000000-0000-4000-8000-000000000006', 'CREATED', 'AVAILABLE', T«-5 09:00»),
    ('9a000000-0000-4000-8000-000000000003', 'a1000000-0000-4000-8000-000000000002', 'ASKED', 'PENDING', NULL);
INSERT INTO team_time_poll_cells (poll_id, user_id, slot_start, day) VALUES
    ('9a000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000001', T«+5 19:00», NULL),
    ('9a000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000001', T«+5 19:30», NULL),
    ('9a000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000002', T«+5 19:00», NULL),
    ('9a000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000001', NULL, D«+20»),
    ('9a000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000002', NULL, D«+20»),
    ('9a000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000003', NULL, D«+20»),
    ('9a000000-0000-4000-8000-000000000002', 'a1000000-0000-4000-8000-000000000003', NULL, D«+21»),
    ('9a000000-0000-4000-8000-000000000003', 'a1000000-0000-4000-8000-000000000006', NULL, D«+9»);

-- ============================================================ 설정
-- 지수는 근무 종료 질문과 모임 알림을 껐다. 다른 사람은 줄이 없다(기본값으로 읽힌다).
INSERT INTO notification_settings (user_id, updated_at, push_enabled, requested_analysis_enabled, event_reminder_enabled, held_request_enabled,
                                   marketing_push_enabled, shared_challenge_enabled, team_enabled, shift_overtime_ask_enabled) VALUES
    ('a1000000-0000-4000-8000-000000000001', T«-10 09:00», TRUE, TRUE, TRUE, TRUE, FALSE, TRUE, FALSE, FALSE);

-- ============================================================ 더 담은 운영 모양(PR-0b)
-- 7e..07 모임장 없는 숨긴 모임: 운영자가 숨긴 뒤 모임장이 탈퇴했다(설계 6절 — 지금은 숨긴 모임의 모임장 탈퇴를 막지 않는다. 앞으로 막고, 이미 있는 줄은 PR-D가 다룬다).
INSERT INTO teams (id, name_enc, description_enc, color, visibility, join_policy, ends_at, end_policy, status, archived_at,
                   delete_requested_at, purge_at, created_at, updated_at, version, moderated_hidden_at) VALUES
    ('7e000000-0000-4000-8000-000000000007', ENC«주인 없는 모임», NULL, '#556677', 'PRIVATE', 'AUTO', NULL, NULL, 'ACTIVE', NULL,
     NULL, NULL, T«-65 10:00», T«-6 10:00», 1, T«-7 10:00»);
INSERT INTO team_members (team_id, user_id, role, joined_at, joined_generation) VALUES
    ('7e000000-0000-4000-8000-000000000007', 'a1000000-0000-4000-8000-000000000002', 'MEMBER', T«-60 10:00», 1);

-- 0f..04 직접 배정 근무표, 아직 게시 안 함(살아 있음): 게시 차수 0 + 다듬기 차수 1 칸 둘(일정 없음).
-- 0f..05 신청을 닫고 대안 고르는 중(CHOOSING): 계산 50..03이 대안 둘(cd..03·cd..04)을 냈고 아직 고르지 않았다.
INSERT INTO rosters (id, team_id, title_enc, start_date, end_date, mode, status, request_deadline, rules, rules_version, template_id, published_revision,
                     created_by, created_at, updated_at, deleted_at, timezone, location_enc, notes_enc, reminder_minutes, applied_reminder_minutes,
                     requests_due_notified_at)
SELECT r.id::uuid, '7e000000-0000-4000-8000-000000000001', r.title, r.start_date, r.end_date, r.mode, r.status, r.deadline, t.body, 1, t.id,
       0, 'a1000000-0000-4000-8000-000000000001', r.created_at, r.created_at, NULL, 'Asia/Seoul', NULL, NULL, '{}'::int[], NULL, r.due_notified
  FROM (VALUES ('0f000000-0000-4000-8000-000000000004', ENC«1월 근무표», D«+50», D«+56», 'DIRECT', 'EDITING', NULL::timestamptz,
                T«-3 10:00», NULL::timestamptz),
               ('0f000000-0000-4000-8000-000000000005', ENC«2월 신청», D«+60», D«+66», 'REQUESTS', 'CHOOSING', T«-1 21:00»,
                T«-6 10:00», T«-1 21:00»))
       AS r(id, title, start_date, end_date, mode, status, deadline, created_at, due_notified)
 CROSS JOIN roster_templates t
 WHERE t.id = '7a000000-0000-4000-8000-000000000001';
INSERT INTO roster_members (roster_id, user_id, position_ids, weekly_max_days, joined, added_at, first_published_revision, left_at, left_reason) VALUES
    ('0f000000-0000-4000-8000-000000000004', 'a1000000-0000-4000-8000-000000000001', '{barista,cashier}', NULL, 'START', T«-3 10:00», NULL, NULL, NULL),
    ('0f000000-0000-4000-8000-000000000004', 'a1000000-0000-4000-8000-000000000002', '{barista}', NULL, 'START', T«-3 10:00», NULL, NULL, NULL),
    ('0f000000-0000-4000-8000-000000000005', 'a1000000-0000-4000-8000-000000000001', '{barista,cashier}', NULL, 'START', T«-6 10:00», NULL, NULL, NULL),
    ('0f000000-0000-4000-8000-000000000005', 'a1000000-0000-4000-8000-000000000003', '{cashier}', NULL, 'START', T«-6 10:00», NULL, NULL, NULL);
INSERT INTO roster_assignments (id, roster_id, revision, user_id, work_date, shift_id, position_id, origin, waived, forced, created_at, updated_at,
                                schedule_id, swap_id) VALUES
    ('0a000000-0000-4000-8000-000000000a01', '0f000000-0000-4000-8000-000000000004', 1, 'a1000000-0000-4000-8000-000000000002', D«+50», 'open', 'barista', 'MANUAL', FALSE, FALSE,
     T«-3 10:10», T«-3 10:10», NULL, NULL),
    ('0a000000-0000-4000-8000-000000000a02', '0f000000-0000-4000-8000-000000000004', 1, 'a1000000-0000-4000-8000-000000000001', D«+51», 'close', 'cashier', 'MANUAL', FALSE, FALSE,
     T«-3 10:11», T«-3 10:11», NULL, NULL);
INSERT INTO roster_solve_runs (id, roster_id, kind, status, outcome, triggered_by, requested_by, keep_manual, allow_short_cells, relax_type, relax_value,
                               seed_offset, time_limit_seconds, input_hash, draft_hash, conflict, shortages, feasible, elapsed_ms, failure, attempts,
                               lease_until, created_at, queued_at, started_at, finished_at) VALUES
    ('50000000-0000-4000-8000-000000000003', '0f000000-0000-4000-8000-000000000005', 'FULL', 'DONE', 'FOUND', 'OWNER', 'a1000000-0000-4000-8000-000000000001',
     FALSE, FALSE, NULL, NULL, 0, 30, NULL, NULL, NULL, NULL, TRUE, 3100, NULL, 1, NULL, T«-1 21:00», T«-1 21:00», T«-1 21:00», T«-1 21:01»);
INSERT INTO roster_candidates (id, run_id, roster_id, rank, candidate_character, scores, assignments, created_at, chosen_at, applied_at, previous_assignments,
                               applied_hash, undone_at) VALUES
    ('cd000000-0000-4000-8000-000000000003', '50000000-0000-4000-8000-000000000003', '0f000000-0000-4000-8000-000000000005', 1, 'BALANCED',
     '{"requestsMetPercent":100,"countSpread":0,"weekendSpread":0,"maxConsecutive":1,"violations":0}'::jsonb,
     ('[{"userId":"a1000000-0000-4000-8000-000000000001","date":"' || D«+60» || '","shiftId":"open","positionId":"barista"},'
      || '{"userId":"a1000000-0000-4000-8000-000000000003","date":"' || D«+61» || '","shiftId":"close","positionId":"cashier"}]')::jsonb,
     T«-1 21:01», NULL, NULL, NULL, NULL, NULL),
    ('cd000000-0000-4000-8000-000000000004', '50000000-0000-4000-8000-000000000003', '0f000000-0000-4000-8000-000000000005', 2, 'EVEN_COUNTS',
     '{"requestsMetPercent":90,"countSpread":0,"weekendSpread":1,"maxConsecutive":1,"violations":0}'::jsonb,
     ('[{"userId":"a1000000-0000-4000-8000-000000000003","date":"' || D«+60» || '","shiftId":"close","positionId":"cashier"},'
      || '{"userId":"a1000000-0000-4000-8000-000000000001","date":"' || D«+61» || '","shiftId":"open","positionId":"barista"}]')::jsonb,
     T«-1 21:01», NULL, NULL, NULL, NULL, NULL);

-- 카페팀 메신저 연동(모임에 붙은 연결)과 그 방 — 위 해석(1a..02)·모임 일정(5c..0403)의 방 ROOM-CAFE와 같은 방이다(가짜 값 바꾸기가 같은 값으로 묶는지 본다).
INSERT INTO integration_connections (id, user_id, team_id, provider_key, external_account_id, email, account_label, status, connected_at, created_at, updated_at) VALUES
    ('e1000000-0000-4000-8000-000000000001', 'a1000000-0000-4000-8000-000000000001', '7e000000-0000-4000-8000-000000000001', 'discord', 'GUILD-CAFE',
     'fx-jisoo@example.com', '카페팀 서버', 'CONNECTED', T«-30 09:00», T«-30 09:00», T«-30 09:00»);
INSERT INTO integration_rooms (id, connection_id, external_room_id, name, created_at, updated_at) VALUES
    ('e2000000-0000-4000-8000-000000000001', 'e1000000-0000-4000-8000-000000000001', 'ROOM-CAFE', '카페팀 공지', T«-30 09:01», T«-30 09:01»);

-- 차단 한 쌍(준호 → 바깥). 한쪽이 걸면 양쪽에 안 보인다.
INSERT INTO user_blocks (blocker_id, blocked_id, created_at) VALUES
    ('a1000000-0000-4000-8000-000000000004', 'a1000000-0000-4000-8000-000000000007', T«-4 10:00»);

-- 계산 50..04: 지킬 수 없는 조건 묶음(PROVEN_IMPOSSIBLE). 충돌 요약 글에 모임장이 지은 근무 이름이 들어 있다(가짜 값 바꾸기 대상). 50..02보다 이르다.
INSERT INTO roster_solve_runs (id, roster_id, kind, status, outcome, triggered_by, requested_by, keep_manual, allow_short_cells, relax_type, relax_value,
                               seed_offset, time_limit_seconds, input_hash, draft_hash, conflict, shortages, feasible, elapsed_ms, failure, attempts,
                               lease_until, created_at, queued_at, started_at, finished_at) VALUES
    ('50000000-0000-4000-8000-000000000004', '0f000000-0000-4000-8000-000000000001', 'FULL', 'DONE', 'PROVEN_IMPOSSIBLE', 'OWNER', 'a1000000-0000-4000-8000-000000000001',
     FALSE, FALSE, NULL, NULL, 0, 30, NULL, NULL,
     '{"conditions":[{"type":"CAPABLE_MEMBERS","value":1,"label":"오픈 가능한 멤버 1명","relaxable":false,"suggestedValue":null},
                     {"type":"CAPABLE_MEMBERS","value":2,"label":"마감 가능한 멤버 2명","relaxable":false,"suggestedValue":null},
                     {"type":"WEEKLY_MAX_DAYS","value":5,"label":"주간 최대 근무 5일","relaxable":true,"suggestedValue":6}],
       "summary":"아래 조건을 모두 지키면 이 기간 오픈·마감을 모두 채울 수 없어요."}'::jsonb,
     NULL, FALSE, 2100, NULL, 1, NULL, T«-13 09:00», T«-13 09:00», T«-13 09:00», T«-13 09:01»);
