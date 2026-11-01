package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

/**
 * 제안 별칭 하나({@code interpretations AS <alias>})에 거는 등록 결과 조건. 뜻은 {@code RegistrationOutcomes}에 있고, 여러 화면이
 * 같은 뜻으로 세도록 한 곳에 둔다({@link RequestSql}과 같은 이유).
 */
record ProposalSql(String alias) {

    /** 캘린더에 들어간 제안 — 수락했거나 확인 없이 반영됐다. 반영한 취소를 되돌린 것도 한 번 들어갔다. */
    String registered() {
        return "(" + alias + ".status IN ('ACCEPTED', 'REVERTED'))";
    }

    String edited() {
        return "(" + registered() + " AND " + alias + ".accepted_edited)";
    }

    String automatic() {
        return "(" + registered() + " AND NOT " + alias + ".accepted_edited AND " + alias + ".review_reason IS NULL)";
    }

    String tapped() {
        return "(" + registered() + " AND NOT " + alias + ".accepted_edited AND " + alias
                + ".review_reason IS NOT NULL)";
    }

    /**
     * 다시 보내기가 거둔 옛 제안. 재시도가 제안을 남기면 원래 요청의 대기 제안을 거절로 닫는다({@code SupersedeRetriedProposals}) —
     * 사람이 거절한 것이 아니다. 대화에서 닫은 것({@code dismissed_by_request_id})은 사람이 말로 거절한 것이라 여기 들지 않는다.
     */
    String superseded() {
        return "(" + alias + ".status = 'REJECTED' AND " + alias + ".dismissed_by_request_id IS NULL AND EXISTS ("
                + "SELECT 1 FROM interpretation_jobs oj"
                + " JOIN interpretation_jobs rj ON rj.retried_from_job_id = oj.id AND rj.interpretation_id IS NOT NULL"
                + " JOIN interpretations seed ON seed.id = oj.interpretation_id"
                + " WHERE oj.user_id = " + alias + ".user_id AND seed.user_id = " + alias + ".user_id"
                + " AND (seed.id = " + alias + ".id OR seed.group_id = " + alias + ".group_id)))";
    }

    String rejected() {
        return "(" + alias + ".status = 'REJECTED' AND NOT " + superseded() + ")";
    }

    String pending() {
        return "(" + alias + ".status = 'PENDING')";
    }

    /** 등록 결과에 세는 제안. 고쳐져 새 제안으로 바뀐 것과 다시 보내기가 거둔 것은 어느 쪽도 아니다. */
    String counted() {
        return "(" + alias + ".status <> 'CORRECTED' AND NOT " + superseded() + ")";
    }

    /** 제안이 정해진 때. 이 칸이 생기기 전 행은 만든 때로 가까이 댄다. */
    String resolvedAt() {
        return "COALESCE(" + alias + ".resolved_at, " + alias + ".created_at)";
    }

    /**
     * 캘린더 등록 한 건마다 {@code (user_id, at)}. 손으로 만든 일정(만든 때)과 캘린더에 들어간 AI 제안(정해진 때, 메신저 자동 포함).
     * {@code from}·{@code to}는 파라미터 이름이다.
     */
    static String registrationsBetween(String from, String to) {
        ProposalSql p = new ProposalSql("p");
        return "SELECT s.user_id, s.created_at AS at FROM schedules s"
                + " WHERE NOT EXISTS (SELECT 1 FROM schedule_origins o WHERE o.schedule_id = s.id) AND s.created_at >= :"
                + from + " AND s.created_at < :" + to
                + " UNION ALL"
                + " SELECT p.user_id, " + p.resolvedAt() + " AS at FROM interpretations p"
                + " WHERE " + p.registered() + " AND " + p.resolvedAt() + " >= :" + from + " AND "
                + p.resolvedAt() + " < :" + to;
    }
}
