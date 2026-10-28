-- 고를 후보의 점수 칸을 지운다(D-1 정리의 끝). 점수로 후보를 세우던 대상 찾기가 없어졌고(V20261028_1300·1310), 이 칸은 처음부터
-- 아무도 채우지 않았다. 후보의 차례(position)는 그대로다.
ALTER TABLE interpretation_target_candidates
    DROP COLUMN score;
