-- 한 입력에서 나온 제안 여러 건을 함께 보여줄 수 있게 묶음 id를 둔다.
--
-- 왜: 시간표 사진 한 장이나 단톡 공지 한 줄에 일정이 다섯 개 들어 있어도 제안은 한 건만 남고 넷은
-- 아무 신호 없이 사라졌다. 이제 해석 하나가 행 여러 개를 만든다.
--
-- 테이블을 나누지 않고 nullable 컬럼을 더한다. schedules.interpretation_id와 interpretation_jobs가
-- 이 테이블을 참조하고 목록·수락 경로가 전부 이 행을 읽는다. 묶음을 별도 테이블로 빼면 그 경로를
-- 전부 다시 써야 하는데, 얻는 것은 한 건짜리 해석에는 존재하지도 않는 부모 행 하나다. 이미 쌓인
-- 행은 group_id가 비어 있고, 그것이 곧 "묶이지 않은 제안"이라 손댈 것이 없다.
--
-- truncated는 입력에 상한보다 많은 일정이 있었다는 신호다. 묶음 전체의 성질이라 묶음의 모든 행이
-- 같은 값을 든다. 값을 버리면 초과분이 조용히 사라지고, 그건 한 건만 뽑던 시절의 버그를 상한만 옮겨
-- 되풀이하는 것이다. 이미 쌓인 행은 상한에 걸린 적이 없으므로 기본값 FALSE가 사실과 맞는다.
ALTER TABLE interpretations
    ADD COLUMN group_id  UUID,
    ADD COLUMN truncated BOOLEAN NOT NULL DEFAULT FALSE;
