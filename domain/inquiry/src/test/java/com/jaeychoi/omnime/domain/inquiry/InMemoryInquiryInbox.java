package com.jaeychoi.omnime.domain.inquiry;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.CursorPage;

/** 문의함 대역. 페이지는 넘기지 않고 받은 한도만 적어 둔다 — 커서와 정렬은 저장소 시험이 실제 Postgres로 본다. */
final class InMemoryInquiryInbox implements InquiryInbox {

    private final Map<UUID, UUID> owners = new LinkedHashMap<>();
    private final Map<UUID, InquiryDetail> inquiries = new LinkedHashMap<>();
    private final List<Integer> requestedLimits = new ArrayList<>();
    private final List<UUID> seenMarks = new ArrayList<>();

    void store(UUID owner, InquiryDetail inquiry) {
        owners.put(inquiry.id(), owner);
        inquiries.put(inquiry.id(), inquiry);
    }

    List<Integer> requestedLimits() {
        return requestedLimits;
    }

    /** 읽음을 적으려 한 문의들 — 이미 읽은 것을 다시 적으려 했는지까지 보인다. */
    List<UUID> seenMarks() {
        return seenMarks;
    }

    @Override
    public CursorPage<InquirySummary> findPage(UUID userId, String cursor, int limit) {
        requestedLimits.add(limit);
        return new CursorPage<>(List.of(), null, false);
    }

    @Override
    public Optional<InquiryDetail> findOwn(UUID userId, UUID inquiryId) {
        return userId.equals(owners.get(inquiryId)) ? Optional.of(inquiries.get(inquiryId)) : Optional.empty();
    }

    @Override
    public void markAnswerSeen(UUID userId, UUID inquiryId, Instant seenAt) {
        seenMarks.add(inquiryId);
        InquiryDetail current = inquiries.get(inquiryId);
        if (userId.equals(owners.get(inquiryId)) && current.answerUnseen()) {
            inquiries.put(
                    inquiryId,
                    new InquiryDetail(
                            current.id(),
                            current.category(),
                            current.title(),
                            current.content(),
                            current.status(),
                            current.createdAt(),
                            current.answer(),
                            current.answeredAt(),
                            seenAt));
        }
    }

    @Override
    public long countUnreadAnswers(UUID userId) {
        return inquiries.values().stream()
                .filter(inquiry -> userId.equals(owners.get(inquiry.id())))
                .filter(InquiryDetail::answerUnseen)
                .count();
    }
}
