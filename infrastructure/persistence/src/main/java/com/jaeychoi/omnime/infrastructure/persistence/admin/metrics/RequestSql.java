package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import java.util.List;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;

/**
 * 해석 잡 별칭 하나({@code interpretation_jobs AS <alias>})에 거는 "요청" 조건. 한눈에·AI로 등록·활성화·기능·회원 활동이 <b>같은 뜻으로</b>
 * 세도록 한 곳에 둔다 — 화면마다 조건을 따로 적으면 "요청 수"가 화면마다 달라진다. 뜻은 도메인 record의 javadoc에 있고, 여기는 그
 * 뜻을 SQL로 옮긴 것이다. 조각은 리터럴과 별칭뿐이고, 바깥 값은 이름 붙은 파라미터({@code :userSources})로 간다.
 */
record RequestSql(String alias) {

    /** {@code :userSources}에 넣는 값 — 사용자가 스스로 보낼 수 있는 출처(글·사진·음성·공유). 나머지는 연동 제공자 키다. */
    static List<String> userSources() {
        return InterpretationSource.userSubmittedValues();
    }

    /**
     * 사용자가 보낸 요청(뿌리). 메신저에서 흘러들어온 것(연동 연결이 있거나 출처가 사용자가 댈 수 있는 값이 아니다)이 아니고, 다시
     * 보내기가 아니다. AI 분석({@code purpose = ANALYZE})도 사용자가 누른 것이라 들어간다.
     */
    String userRequest() {
        return alias + ".retried_from_job_id IS NULL AND " + alias + ".source_connection_id IS NULL AND " + alias
                + ".input_source IN (:userSources)";
    }

    /** 보낸 방식. 순서가 곧 우선순위다(메신저 → AI 분석 → 메모 → 출처 그대로). */
    String method() {
        return "CASE WHEN " + alias + ".source_connection_id IS NOT NULL OR " + alias
                + ".input_source NOT IN (:userSources) THEN 'messenger'"
                + " WHEN " + alias + ".purpose = 'ANALYZE' THEN 'analysis'"
                + " WHEN EXISTS (SELECT 1 FROM interpretation_job_messages m WHERE m.job_id = " + alias
                + ".id AND m.memos_enc IS NOT NULL) THEN 'memo'"
                + " ELSE " + alias + ".input_source END";
    }

    /**
     * {@code roots(id, …)} CTE 뒤에 붙여 요청마다의 결과를 내는 CTE들. 문장 머리는 {@code WITH RECURSIVE}여야 한다.
     *
     * <ul>
     *   <li>{@code family(root_id, job_id)} — 요청과 그 다시 보내기들.
     *   <li>{@code root_props(root_id, pid, type, counted, registered, tapped, automatic, edited, rejected, pending)} — 그 잡들이
     *       남긴 제안. 잡은 첫 제안 하나만 가리키므로 묶음({@code group_id})으로 넓힌다.
     *   <li>{@code root_outcomes(root_id, outcome, proposals, registered)} — 요청 하나의 결과. 제안이 하나라도 있으면
     *       {@code found}, 없으면 마지막으로 보낸 잡의 상태다.
     * </ul>
     */
    static String rootOutcomes() {
        ProposalSql p = new ProposalSql("p");
        return """
                family AS (
                    SELECT r.id AS root_id, r.id AS job_id FROM roots r
                    UNION ALL
                    SELECT f.root_id, c.id FROM family f JOIN interpretation_jobs c ON c.retried_from_job_id = f.job_id
                ),
                family_jobs AS (
                    SELECT f.root_id, j.id, j.status, j.created_at, j.interpretation_id
                      FROM family f JOIN interpretation_jobs j ON j.id = f.job_id
                ),
                last_status AS (
                    SELECT DISTINCT ON (root_id) root_id, status
                      FROM family_jobs
                     ORDER BY root_id, created_at DESC, id DESC
                ),
                root_props AS (
                    SELECT DISTINCT fj.root_id, p.id AS pid, p.type,
                """
                + p.counted() + " AS counted, "
                + p.registered() + " AS registered, "
                + p.tapped() + " AS tapped, "
                + p.automatic() + " AS automatic, "
                + p.edited() + " AS edited, "
                + p.rejected() + " AS rejected, "
                + p.pending() + " AS pending"
                + """

                      FROM family_jobs fj
                      JOIN interpretations seed ON seed.id = fj.interpretation_id
                      JOIN interpretations p
                        ON p.user_id = seed.user_id AND (p.id = seed.id OR p.group_id = seed.group_id)
                ),
                prop_counts AS (
                    SELECT root_id,
                           count(*) AS any_props,
                           count(*) FILTER (WHERE counted) AS proposals,
                           count(*) FILTER (WHERE registered) AS registered
                      FROM root_props
                     GROUP BY root_id
                ),
                root_outcomes AS (
                    SELECT r.id AS root_id,
                           CASE WHEN COALESCE(pc.any_props, 0) > 0 THEN 'found'
                                WHEN ls.status IN ('PENDING', 'RUNNING', 'WAITING') THEN 'in_progress'
                                WHEN ls.status = 'HELD' THEN 'held'
                                WHEN ls.status = 'NO_SCHEDULE' THEN 'no_schedule'
                                WHEN ls.status = 'FAILED' THEN 'failed'
                                WHEN ls.status = 'DONE' THEN 'answered'
                                ELSE lower(ls.status) END AS outcome,
                           COALESCE(pc.proposals, 0) AS proposals,
                           COALESCE(pc.registered, 0) AS registered
                      FROM roots r
                      LEFT JOIN prop_counts pc ON pc.root_id = r.id
                      LEFT JOIN last_status ls ON ls.root_id = r.id
                )
                """;
    }
}
