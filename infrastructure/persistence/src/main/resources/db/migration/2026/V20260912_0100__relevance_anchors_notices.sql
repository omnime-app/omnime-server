-- 공지형 일정 문장을 기준에 더한다.
--
-- 시드 앵커는 전부 짧은 대화 한 줄이다. 연동한 공지 채널에서 실제로 오는 것은 "일시: … / 장소: …",
-- "신청기간: … ~ …"처럼 항목을 나열한 긴 안내문이고, 2026-09-11에 로컬 모델로 잰 두 공지(행사 일시·장소가
-- 분명한 워크숍 안내, 신청기간·탐방기간이 있는 모집 안내)는 전체로 +0.017 / +0.024, 문단으로 나눠도 최고
-- +0.028 / +0.030이라 문턱 0.03에서 둘 다 걸렸다. 09-06 밤 앵커가 채워진 뒤로 그 채널의 메시지가 하나도
-- 저장되지 않았다.
--
-- 임계값은 건드리지 않는다. 판정이 흔들릴 때 앵커를 먼저 보는 것이 이 저장소의 순서다.
INSERT INTO interpretation_relevance_anchors (id, kind, text) VALUES
    (gen_random_uuid(), 'SCHEDULE', '행사 일정: 9월 20일(토) 오후 2시, 장소: 본관 3층 세미나실'),
    (gen_random_uuid(), 'SCHEDULE', '신청기간: 10월 1일(수) ~ 10월 7일(화) 18:00까지'),
    (gen_random_uuid(), 'SCHEDULE', '[안내] 다음 주 수요일 오후 7시에 온라인 설명회를 진행합니다'),
    (gen_random_uuid(), 'SCHEDULE', '워크숍 안내 — 일시: 11월 3일 14:00~17:00 / 장소: 대강당'),
    (gen_random_uuid(), 'SCHEDULE', '모집 마감은 9월 30일 자정입니다'),
    (gen_random_uuid(), 'SCHEDULE', '최종 합격자 발표 예정일: 10월 15일(수)'),
    (gen_random_uuid(), 'SCHEDULE', '참가 신청은 이번 주 금요일까지 링크로 받습니다'),
    (gen_random_uuid(), 'SCHEDULE', '교육 기간: 10월 13일 ~ 11월 7일, 매주 화·목 저녁 7시'),
    (gen_random_uuid(), 'SCHEDULE', '[공지] 정기 멘토링은 매월 첫째 주 목요일 오후 4시에 진행됩니다'),
    (gen_random_uuid(), 'SCHEDULE', '행사 당일 오후 1시까지 입장해 주세요'),
    (gen_random_uuid(), 'SCHEDULE', '프로그램 기간 중 방문 일정은 개별 안내드릴 예정입니다'),
    (gen_random_uuid(), 'SCHEDULE', 'Registration is open until October 7, 6pm'),
    (gen_random_uuid(), 'SCHEDULE', 'Event: September 20 (Sat) 2pm, Room 301'),
    (gen_random_uuid(), 'SCHEDULE', 'Info session next Wednesday at 7pm'),
    (gen_random_uuid(), 'SCHEDULE', 'Application deadline: September 30')
ON CONFLICT (kind, text) DO NOTHING;

-- 일정 쪽만 늘리므로 점수는 전체적으로 위로 밀린다. 같은 날 로컬 모델로 다시 재니 두 공지가 +0.046 /
-- +0.032로 통과했고, FilterRateProbe의 잡담 90줄 중 통과는 더하기 전과 같은 2줄, 일정·못 본 일정 통과
-- 수도 그대로였다. 워크숍 안내는 문턱을 겨우 넘으므로, 실사용에서 잡담이 함께 올라오는지와 비슷한
-- 공지가 여전히 걸리는지는 선별 워커가 남기는 "screening rejected" 로그의 점수로 계속 본다.
