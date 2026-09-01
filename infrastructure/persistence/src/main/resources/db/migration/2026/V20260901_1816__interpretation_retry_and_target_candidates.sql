-- 왜 빈손으로 끝났는지, 재시도 사슬이 얼마나 깊은지, 그리고 사용자가 고를 후보.

-- 빈손으로 끝난 이유. **사용자에게 무엇을 고쳐 말하라고 안내할 근거다.**
--
-- 지금까지는 상태(NO_SCHEDULE)만 남아서 "일정을 찾지 못했어요" 한 마디밖에 할 수 없었다. 일정 얘기가
-- 아니었던 것과, 일정은 읽었는데 시각을 못 풀어 버린 것은 사용자가 고쳐 말할 것이 다르다 — 뒤쪽은
-- "언제인지 알려주세요"가 정확한 안내다. 그 판정은 해석하는 순간에만 알 수 있어 여기 적어 둔다.
ALTER TABLE interpretation_jobs
    ADD COLUMN failure_reason VARCHAR(32),
    -- 원본에서 몇 번째 재시도인지. 사슬이 끝없이 이어지는 것을 막는 데만 쓴다. 이미 쌓인 행은
    -- retried_from_job_id 유무로 0이나 1이 되지만, 옛 행을 되짚어 고칠 이유가 없어 전부 0으로 둔다 —
    -- 상한을 한 칸 더 쓸 수 있을 뿐 사슬이 무한해지지는 않는다.
    ADD COLUMN retry_depth INT NOT NULL DEFAULT 0;

-- 변경·취소 제안이 가리킬 수 있었던 일정들. 서버가 하나를 고르지 못했을 때 사용자에게 내민다.
--
-- **jsonb 컬럼이 아니라 링크 행인 이유는 자산 링크와 같다.** 일정이 지워진 뒤에도 죽은 id가 남으면
-- 사용자에게 없는 일정을 후보로 내밀게 된다. FK가 그것을 알아서 막는다.
CREATE TABLE interpretation_target_candidates (
    interpretation_id UUID NOT NULL REFERENCES interpretations(id) ON DELETE CASCADE,
    schedule_id       UUID NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,
    -- 점수가 높은 것부터. 사용자가 가장 그럴듯한 것을 먼저 본다.
    position          SMALLINT NOT NULL,
    -- 왜 이것이 후보였는지. 가중치를 실사용 분포 위에서 다시 고르려면 남아 있어야 한다.
    score             DOUBLE PRECISION,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (interpretation_id, schedule_id)
);

-- 여는 질의는 "이 제안의 후보 전부"와 "이 제안들의 후보 전부" 둘뿐이고, 기본키의 앞 컬럼이 그대로
-- 쓰인다. 추가 인덱스를 만들지 않는다.
