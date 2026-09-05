-- 문의에 답변을 적을 자리. 접수만 있던 표에 답변 쪽 세 칸이 붙는다.
--
-- 답변자를 admins로 참조하되 CASCADE를 걸지 않는다. 관리자를 지워서 그가 쓴 답을 지울 수 있으면
-- "누가 답했나"가 남지 않고, 그래서 관리자 계정은 애초에 지우지 않고 status로만 막는다 —
-- admin_audit_logs와 같은 판단이다.
ALTER TABLE inquiries
    ADD COLUMN answer      TEXT,
    ADD COLUMN answered_at TIMESTAMPTZ,
    ADD COLUMN answered_by UUID REFERENCES admins(id);

-- 상태와 답변 세 칸이 어긋나지 못하게 막는다. 갈리면 "답변 완료인데 답이 없는" 문의가 화면에
-- 나타나고, 그건 사용자에게는 답을 기다리다 끝난 것으로 보인다. 애플리케이션이 조건부 UPDATE로
-- 한꺼번에 채우지만, 그 경로를 거치지 않고 들어온 값까지 막는 자리는 여기다.
ALTER TABLE inquiries
    ADD CONSTRAINT ck_inquiries_answer_is_whole CHECK (
        (status <> 'ANSWERED' AND answer IS NULL AND answered_at IS NULL AND answered_by IS NULL)
        OR (status = 'ANSWERED' AND answer IS NOT NULL AND answered_at IS NOT NULL AND answered_by IS NOT NULL)
    );

-- 콘솔의 목록은 "미답변만, 최근 접수순"이 기본이고 커서가 (created_at, id)다. 정렬과 커서 비교가
-- 같은 인덱스를 타야 페이지를 넘길수록 느려지지 않는다.
CREATE INDEX idx_inquiries_status_created_at ON inquiries (status, created_at DESC, id DESC);
