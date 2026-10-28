package com.jaeychoi.omnime.domain.support;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 건 저장소. <b>상태 바꾸기는 전부 조건부 쓰기다</b> — 지금 상태와 버전이 맞을 때만 바꾸고, 바꾼 줄이 없으면 {@code false}다. 두 운영자가
 * 같이 누르거나 콘솔과 운영 채널이 겹쳐도 한쪽만 된다.
 */
public interface SupportCases {

    Optional<SupportCase> find(UUID id);

    /** 새 건을 넣는다. 같은 문의의 건, 같은 대상의 열린 신고 건이 이미 있으면 넣지 않고 {@code false}다(유니크 색인). */
    boolean open(SupportCase supportCase);

    /** 이 대상의 열린 신고 건. 같은 대상의 신고는 건 하나로 모은다. */
    Optional<SupportCase> findOpenReport(SupportCase.ReportTarget target);

    /** 이 사람이 {@code since} 뒤로 연 문의 건 수. 하루 상한을 셀 때 쓴다. */
    int inquiriesOpenedSince(UUID ownerId, Instant since);

    /**
     * 콘솔에서 이 문의에 답했으면 열린 건을 닫는다 — 같은 트랜잭션에서 문의 행에 적힌 답한 관리자로. 운영 채널의 버튼으로 답하는 중(실행 중)인
     * 건은 건드리지 않는다. 그쪽은 버튼이 닫는다.
     */
    boolean closeForAnsweredInquiry(UUID inquiryId, Instant at);

    /** 콘솔에서 이 신고(와 같은 대상의 신고)를 처리했으면 열린 건을 닫는다. 실행 중인 건은 건드리지 않는다. */
    boolean closeForResolvedReport(UUID reportId, Instant at);

    /** {@code from}·{@code expectedVersion}일 때만 {@code to}로 바꾸고 버전을 하나 올린다. */
    boolean transition(UUID id, CaseState from, int expectedVersion, CaseState to);

    /** 실행 중({@link CaseState#DECIDING})인 건을 닫는다. */
    boolean close(UUID id, CaseState to, CaseDecision decision, UUID operatorId, Instant at);

    /** 실행이 실패했을 때 {@link CaseState#DECIDING}을 기다림으로 되돌린다. 버전은 그대로라 같은 버튼을 다시 누를 수 있다. */
    boolean revertToAwaiting(UUID id);

    /**
     * 중간 안내 한 통을 적는다. 건이 열려 있고 지금까지 보낸 수가 {@code max}보다 적을 때만 적는다 — 셈과 쓰기가 한 조건이다.
     *
     * @return 적었으면 true
     */
    boolean recordProgressNote(UUID caseId, String body, UUID operatorId, Instant at, int max);

    /**
     * 운영 채널에 아직 올리지 않은 기다림 건을 집어 간다. 집는 순간 올리기를 시도했다고 적는다 — <b>한 번만 올린다</b>. 실패해도 다시 올리지
     * 않고(같은 알림 두 번 금지), 콘솔 목록에 남는다.
     */
    List<SupportCase> claimUnposted(int limit, Instant at);

    /** 운영 채널에 올린 메시지의 자리. */
    void recordOpsMessage(UUID caseId, String messageRef);

    Optional<String> opsMessage(UUID caseId);

    /**
     * 분류할 건을 집는다 — 분류 중이고, 아무도 집지 않았거나 {@code staleBefore}보다 먼저 집혀 멈춘 것. 집는 순간 집은 때와 횟수를 적는다.
     */
    List<SupportCase> claimForTriage(int limit, Instant at, Instant staleBefore);

    /** 이 건을 지금까지 집은 횟수. */
    int triageAttempts(UUID caseId);

    /** 분류를 마친다. 분류 중일 때만 바뀐다 — 그 사이 콘솔에서 답했으면 아무것도 하지 않는다. */
    boolean completeTriage(
            UUID caseId,
            CaseState to,
            CaseTopic topic,
            Optional<String> opsReason,
            Optional<CaseProposal> proposal,
            Optional<String> replyOnConfirm,
            Optional<String> replyOnDismiss,
            Instant at);

    /** 조사할 건을 집는다 — 조사 중이고, 아무도 집지 않았거나 {@code staleBefore}보다 먼저 집혀 멈춘 것. */
    List<SupportCase> claimForInvestigation(int limit, Instant at, Instant staleBefore);

    /** 조사 결과를 남긴다(콘솔에서도 본다). */
    void recordInvestigation(
            UUID caseId, com.jaeychoi.omnime.domain.support.investigate.Investigation result, Instant at);

    /**
     * 조사를 마치고 기다림으로 돌린다(버전 +1 — 조사 전의 버튼은 낡는다). 문의의 [확인] 말이 조사로 바뀌었으면 함께 바꾸고, [확인]을 실행할
     * 제안도 단다. 조사 중일 때만 바뀐다.
     */
    boolean finishInvestigation(UUID caseId, Optional<String> replyOnConfirm, Instant at);

    /** 이 사람에게 {@code since} 뒤로 자동 답한 수. */
    int autoRepliesSince(UUID ownerId, Instant since);
}
