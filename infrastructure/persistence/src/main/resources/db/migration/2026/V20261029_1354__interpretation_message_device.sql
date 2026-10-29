-- 앱이 AI 대화의 말과 함께 실은 기기 문맥. {"settings":{"themeId":"dusk","textStep":3,"weekStart":"MONDAY",
-- "coloredWeekends":["SATURDAY","SUNDAY"],"holidaysVisible":true,"timezoneFollowsDevice":true}} JSON 객체다.
-- 기기 설정 값뿐이라 잠그지 않는다(고른 것과 같다). 원소로 질의할 일이 없어 글 칸에 둔다. 싣지 않은 말(메신저·분석·옛 요청)은 비어 있다.
ALTER TABLE interpretation_job_messages ADD COLUMN device TEXT;
