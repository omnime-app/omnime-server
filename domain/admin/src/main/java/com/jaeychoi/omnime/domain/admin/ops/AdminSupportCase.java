package com.jaeychoi.omnime.domain.admin.ops;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 콘솔의 문의·신고 상세에 붙는 운영 건 — 운영 채널 메시지에만 남던 것(Omni 판단·제안·중간 안내·마무리·조사)을 콘솔에서도 본다. 관리자만 본다.
 * <b>표에 있는 것만 싣는다.</b> 분류의 확신도는 저장하지 않으므로 없다. 봇 토큰·운영 채널 메시지 자리·로그 파일 경로는 싣지 않는다.
 *
 * <p>값의 이름은 {@code domain:support}의 열거 그대로다(도메인끼리 잇지 않으므로 글자로 든다) — kind {@code INQUIRY}·{@code REPORT},
 * state {@code TRIAGING}·{@code AUTO_REPLIED}·{@code AWAITING}·{@code DECIDING}·{@code INVESTIGATING}·{@code CONFIRMED}·
 * {@code DISMISSED}, topic은 {@code CaseTopic}.
 *
 * @param inquiryId 문의 건이면 그 문의
 * @param targetType 신고 건이면 대상의 종류
 * @param targetId 신고 건이면 대상
 * @param opsReason Omni가 적은 판단 까닭(운영자만 본다). 분류 전이면 비어 있다
 * @param proposal [확인]이 실행할 것. 없으면 비어 있다
 * @param replyOnConfirm [확인]을 누르면 사용자에게 갈 글(틀·나가는 문 검사를 지난 것)
 * @param replyOnDismiss [무시]를 누르면 갈 글
 * @param progressNotes 보낸 중간 안내, 보낸 차례
 * @param decision 마무리. 닫히지 않았거나 자동 답으로 닫혔으면 비어 있다
 * @param investigations 조사 결과, 남긴 차례. [조사]를 여러 번 누를 수 있어 목록이다
 * @param updatedAt 마지막으로 바뀐 때
 */
public record AdminSupportCase(
        UUID id,
        String kind,
        UUID inquiryId,
        String targetType,
        UUID targetId,
        String state,
        String topic,
        String opsReason,
        Proposal proposal,
        String replyOnConfirm,
        String replyOnDismiss,
        List<ProgressNote> progressNotes,
        Decision decision,
        List<Investigation> investigations,
        Instant createdAt,
        Instant updatedAt) {

    public AdminSupportCase {
        progressNotes = List.copyOf(progressNotes);
        investigations = List.copyOf(investigations);
    }

    /**
     * @param kind {@code SEND_REPLY}(문의 — replyOnConfirm을 보낸다)·{@code RESOLVE}(신고 — 조치한다)
     * @param action 신고면 {@code SUSPEND_USER}·{@code HIDE_TEAM}·{@code NONE}
     * @param suspendDays 정지면 그 기간. 비어 있으면 풀 때까지
     */
    public record Proposal(String kind, String action, Integer suspendDays) {}

    /** @param sentByEmail 보낸 관리자의 이메일. 계정을 찾지 못하면 비어 있다 */
    public record ProgressNote(String body, UUID sentById, String sentByEmail, Instant createdAt) {}

    /**
     * @param decision 누른 버튼 — {@code CONFIRM}·{@code DISMISS}·{@code REPLY}. 콘솔에서 답하거나 처리해서 닫혔어도 여기 남는다
     * @param decidedByEmail 누른 관리자의 이메일. 계정을 찾지 못하면 비어 있다
     */
    public record Decision(String decision, UUID decidedById, String decidedByEmail, Instant decidedAt) {}

    /**
     * 조사 한 번. 확인된 것은 모두 근거 번호를 달고 있다(추론하지 않는다).
     *
     * @param outcome {@code CONFIRMED}(확인된 것이 있다)·{@code INCONCLUSIVE}(결론 없음)
     * @param guidance 사용자에게 안내할 것의 코드 — {@code RECONNECT_CALENDAR}·{@code RECONNECT_MESSENGER}·
     *     {@code CHECK_NOTIFICATIONS}·{@code UPDATE_APP}·{@code NONE}
     * @param gaps 확인하지 못한 것
     * @param evidence 서버가 번호를 매긴 근거(글은 가렸다)
     * @param droppedUnsupported 근거가 없거나 장부에 없는 번호를 달아 뺀 줄 수
     */
    public record Investigation(
            String outcome,
            String guidance,
            List<Finding> findings,
            List<String> gaps,
            List<Evidence> evidence,
            int droppedUnsupported,
            Instant createdAt) {

        public Investigation {
            findings = List.copyOf(findings);
            gaps = List.copyOf(gaps);
            evidence = List.copyOf(evidence);
        }
    }

    /** @param evidenceIds 받치는 근거 번호({@code e1} …) */
    public record Finding(List<String> evidenceIds, String statement) {
        public Finding {
            evidenceIds = List.copyOf(evidenceIds);
        }
    }

    /**
     * @param id 서버가 매긴 번호({@code e1} …)
     * @param source 어느 도구에서 왔나({@code log}·{@code requests} …)
     */
    public record Evidence(String id, String source, String text) {}
}
