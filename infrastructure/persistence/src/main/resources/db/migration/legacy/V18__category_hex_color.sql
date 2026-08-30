-- 카테고리 색을 고정 팔레트에서 사용자가 직접 넣는 #RRGGBB 헥스로 바꾼다. 컬럼은 이미 VARCHAR(16)이라
-- 폭은 그대로 두고 값만 옮긴다.
--
-- 기존 행은 CategoryColor enum 이름을 담고 있다. 클라이언트가 그 이름으로 실제 그리던 색을 그대로
-- 넣어 화면이 달라지지 않게 한다. 저장 형태는 대문자 하나뿐이므로 이미 헥스인 행은 건드리지 않는다.
UPDATE schedule_categories
SET color = CASE UPPER(color)
        WHEN 'INDIGO' THEN '#6366F2'
        WHEN 'ORANGE' THEN '#F2941A'
        WHEN 'GREEN' THEN '#21B273'
        WHEN 'SLATE' THEN '#637387'
        WHEN 'PINK' THEN '#E85999'
        WHEN 'TEAL' THEN '#1AA6AD'
        WHEN 'BROWN' THEN '#997352'
        WHEN 'RED' THEN '#E64545'
        ELSE color
    END
WHERE color NOT LIKE '#%';

-- schedules.color는 카테고리 색과 무관한 자유 입력 컬럼이고 현재 전부 NULL이라 옮길 값이 없다.
