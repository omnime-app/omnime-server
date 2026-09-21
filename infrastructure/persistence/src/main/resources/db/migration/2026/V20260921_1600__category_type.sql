-- 카테고리의 성격. 이 카테고리로 지정한 일정이 앱에서 어떻게 동작하는지를 정한다 —
-- 체크가 붙는지, 연속을 세는지, 며칠 남았는지.
--
-- NOT NULL DEFAULT 'PLAIN'으로 두면 이미 있는 모든 카테고리가 그 순간 "기본"이 되는데, 이것이 정확히
-- 맞는 뜻이다. 지금 카테고리에는 성격이라는 개념이 없었고, 없었던 것의 이름이 기본이다. nullable로 두면
-- "비어 있음"과 "기본"을 앱이 또 구분해야 한다.
--
-- **쓰고 있던 카테고리의 성격을 여기서 바꾸지 않는다.** 가입 시드의 기본값(마감·할 일 = TODO)은 앞으로
-- 가입하는 사람에게만 적용된다. 배포 한 번으로 바꾸면 어제까지 없던 체크칸이 오늘 일정 다섯 건에 생긴다.
ALTER TABLE schedule_categories
    ADD COLUMN type VARCHAR(16) NOT NULL DEFAULT 'PLAIN'
        CHECK (type IN ('PLAIN', 'TODO', 'TASK', 'CHALLENGE', 'ANNIVERSARY'));
