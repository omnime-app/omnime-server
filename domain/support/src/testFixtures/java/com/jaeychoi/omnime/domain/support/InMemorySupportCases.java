package com.jaeychoi.omnime.domain.support;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 조건부 쓰기와 유니크 색인을 흉내 낸 저장소. */
public class InMemorySupportCases implements SupportCases {

    private final Map<UUID, SupportCase> rows = new ConcurrentHashMap<>();

    public SupportCase put(SupportCase supportCase) {
        rows.put(supportCase.id(), supportCase);
        return supportCase;
    }

    public List<SupportCase> all() {
        return List.copyOf(rows.values());
    }

    @Override
    public Optional<SupportCase> find(UUID id) {
        return Optional.ofNullable(rows.get(id));
    }

    @Override
    public synchronized boolean open(SupportCase supportCase) {
        boolean duplicate = rows.values().stream()
                .anyMatch(row ->
                        (supportCase.inquiryId().isPresent() && row.inquiryId().equals(supportCase.inquiryId()))
                                || (supportCase.target().isPresent()
                                        && row.target().equals(supportCase.target())
                                        && !row.state().closed()));
        if (duplicate) {
            return false;
        }
        rows.put(supportCase.id(), supportCase);
        return true;
    }

    @Override
    public Optional<SupportCase> findOpenReport(SupportCase.ReportTarget target) {
        return rows.values().stream()
                .filter(row ->
                        row.target().equals(Optional.of(target)) && !row.state().closed())
                .findFirst();
    }

    @Override
    public int inquiriesOpenedSince(UUID ownerId, Instant since) {
        return (int) rows.values().stream()
                .filter(row -> row.kind() == CaseKind.INQUIRY
                        && row.ownerId().equals(ownerId)
                        && !row.createdAt().isBefore(since))
                .count();
    }

    private final Map<UUID, String> opsMessages = new ConcurrentHashMap<>();
    private final java.util.Set<UUID> attempted = ConcurrentHashMap.newKeySet();

    @Override
    public synchronized List<SupportCase> claimUnposted(int limit, Instant at) {
        List<SupportCase> claimed = rows.values().stream()
                .filter(row -> row.state() == CaseState.AWAITING && !attempted.contains(row.id()))
                .limit(limit)
                .toList();
        claimed.forEach(row -> attempted.add(row.id()));
        return claimed;
    }

    @Override
    public void recordOpsMessage(UUID caseId, String messageRef) {
        opsMessages.put(caseId, messageRef);
    }

    @Override
    public Optional<String> opsMessage(UUID caseId) {
        return Optional.ofNullable(opsMessages.get(caseId));
    }

    private final Map<UUID, Integer> attempts = new ConcurrentHashMap<>();

    @Override
    public synchronized List<SupportCase> claimForTriage(int limit, Instant at, Instant staleBefore) {
        List<SupportCase> claimed = rows.values().stream()
                .filter(row -> row.state() == CaseState.TRIAGING)
                .limit(limit)
                .toList();
        claimed.forEach(row -> attempts.merge(row.id(), 1, Integer::sum));
        return claimed;
    }

    @Override
    public int triageAttempts(UUID caseId) {
        return attempts.getOrDefault(caseId, 0);
    }

    @Override
    public synchronized boolean completeTriage(
            UUID caseId,
            CaseState to,
            CaseTopic topic,
            Optional<String> opsReason,
            Optional<CaseProposal> proposal,
            Optional<String> replyOnConfirm,
            Optional<String> replyOnDismiss,
            Instant at) {
        SupportCase row = rows.get(caseId);
        if (row == null || row.state() != CaseState.TRIAGING) {
            return false;
        }
        rows.put(
                caseId,
                new SupportCase(
                        row.id(),
                        row.kind(),
                        row.inquiryId(),
                        row.target(),
                        row.ownerId(),
                        to,
                        row.version() + 1,
                        topic,
                        opsReason,
                        proposal,
                        replyOnConfirm,
                        replyOnDismiss,
                        row.progressNotes(),
                        row.decidedBy(),
                        row.decision(),
                        row.decidedAt(),
                        row.createdAt()));
        return true;
    }

    public final Map<UUID, com.jaeychoi.omnime.domain.support.investigate.Investigation> investigations =
            new ConcurrentHashMap<>();

    @Override
    public synchronized List<SupportCase> claimForInvestigation(int limit, Instant at, Instant staleBefore) {
        return rows.values().stream()
                .filter(row -> row.state() == CaseState.INVESTIGATING)
                .limit(limit)
                .toList();
    }

    @Override
    public void recordInvestigation(
            UUID caseId, com.jaeychoi.omnime.domain.support.investigate.Investigation result, Instant at) {
        investigations.put(caseId, result);
    }

    @Override
    public synchronized boolean finishInvestigation(UUID caseId, Optional<String> replyOnConfirm, Instant at) {
        SupportCase row = rows.get(caseId);
        if (row == null || row.state() != CaseState.INVESTIGATING) {
            return false;
        }
        rows.put(
                caseId,
                new SupportCase(
                        row.id(),
                        row.kind(),
                        row.inquiryId(),
                        row.target(),
                        row.ownerId(),
                        CaseState.AWAITING,
                        row.version() + 1,
                        row.topic(),
                        row.opsReason(),
                        replyOnConfirm.isPresent() && row.kind() == CaseKind.INQUIRY
                                ? Optional.of(new CaseProposal.SendReply())
                                : row.proposal(),
                        replyOnConfirm,
                        row.replyOnDismiss(),
                        row.progressNotes(),
                        row.decidedBy(),
                        row.decision(),
                        row.decidedAt(),
                        row.createdAt()));
        return true;
    }

    @Override
    public int autoRepliesSince(UUID ownerId, Instant since) {
        return (int) rows.values().stream()
                .filter(row -> row.ownerId().equals(ownerId) && row.state() == CaseState.AUTO_REPLIED)
                .count();
    }

    @Override
    public boolean closeForAnsweredInquiry(UUID inquiryId, Instant at) {
        return false;
    }

    @Override
    public boolean closeForResolvedReport(UUID reportId, Instant at) {
        return false;
    }

    @Override
    public synchronized boolean transition(UUID id, CaseState from, int expectedVersion, CaseState to) {
        SupportCase row = rows.get(id);
        if (row == null || row.state() != from || row.version() != expectedVersion) {
            return false;
        }
        rows.put(id, with(row, to, row.version() + 1, row.progressNotes()));
        return true;
    }

    @Override
    public synchronized boolean close(UUID id, CaseState to, CaseDecision decision, UUID operatorId, Instant at) {
        SupportCase row = rows.get(id);
        if (row == null || row.state() != CaseState.DECIDING) {
            return false;
        }
        rows.put(
                id,
                new SupportCase(
                        row.id(),
                        row.kind(),
                        row.inquiryId(),
                        row.target(),
                        row.ownerId(),
                        to,
                        row.version(),
                        row.topic(),
                        row.opsReason(),
                        row.proposal(),
                        row.replyOnConfirm(),
                        row.replyOnDismiss(),
                        row.progressNotes(),
                        Optional.of(operatorId),
                        Optional.of(decision),
                        Optional.of(at),
                        row.createdAt()));
        return true;
    }

    @Override
    public synchronized boolean revertToAwaiting(UUID id) {
        SupportCase row = rows.get(id);
        if (row == null || row.state() != CaseState.DECIDING) {
            return false;
        }
        rows.put(id, with(row, CaseState.AWAITING, row.version() - 1, row.progressNotes()));
        return true;
    }

    @Override
    public synchronized boolean recordProgressNote(UUID caseId, String body, UUID operatorId, Instant at, int max) {
        SupportCase row = rows.get(caseId);
        if (row == null || !row.state().acceptsProgressNote() || row.progressNotes() >= max) {
            return false;
        }
        rows.put(caseId, with(row, row.state(), row.version(), row.progressNotes() + 1));
        return true;
    }

    private static SupportCase with(SupportCase row, CaseState state, int version, int notes) {
        return new SupportCase(
                row.id(),
                row.kind(),
                row.inquiryId(),
                row.target(),
                row.ownerId(),
                state,
                version,
                row.topic(),
                row.opsReason(),
                row.proposal(),
                row.replyOnConfirm(),
                row.replyOnDismiss(),
                notes,
                row.decidedBy(),
                row.decision(),
                row.decidedAt(),
                row.createdAt());
    }
}
