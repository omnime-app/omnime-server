package com.jaeychoi.omnime.domain.inquiry;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 문의함 대역. 페이지는 넘기지 않고 받은 한도만 적어 둔다 — 커서와 정렬은 저장소 시험이 실제 Postgres로 본다. 읽지 않음은 저장소와 같은
 * 규칙(마지막으로 말한 때가 마지막으로 연 때보다 뒤)이다.
 */
final class InMemoryInquiryInbox implements InquiryInbox {

    private final Map<UUID, UUID> owners = new LinkedHashMap<>();
    private final Map<UUID, InquiryDetail> inquiries = new LinkedHashMap<>();
    private final Map<UUID, Instant> seen = new LinkedHashMap<>();
    private final List<Integer> requestedLimits = new ArrayList<>();
    private final List<UUID> seenMarks = new ArrayList<>();

    void store(UUID owner, InquiryDetail inquiry) {
        owners.put(inquiry.id(), owner);
        inquiries.put(inquiry.id(), inquiry);
    }

    List<Integer> requestedLimits() {
        return requestedLimits;
    }

    /** 연 때를 적으려 한 문의들. */
    List<UUID> seenMarks() {
        return seenMarks;
    }

    Optional<Instant> seenAt(UUID inquiryId) {
        return Optional.ofNullable(seen.get(inquiryId));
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
    public void markSeen(UUID userId, UUID inquiryId, Instant seenAt) {
        seenMarks.add(inquiryId);
        if (userId.equals(owners.get(inquiryId))) {
            seen.merge(inquiryId, seenAt, (before, now) -> now.isAfter(before) ? now : before);
        }
    }

    @Override
    public long countUnread(UUID userId) {
        return inquiries.values().stream()
                .filter(inquiry -> userId.equals(owners.get(inquiry.id())))
                .filter(this::unread)
                .count();
    }

    private boolean unread(InquiryDetail inquiry) {
        Optional<Instant> latest = Stream.concat(
                        Stream.ofNullable(inquiry.answeredAt()),
                        inquiry.notes().stream().map(InquiryNote::createdAt))
                .max(Comparator.naturalOrder());
        Instant seenAt = seen.get(inquiry.id());
        return latest.map(at -> seenAt == null || at.isAfter(seenAt)).orElse(false);
    }
}
