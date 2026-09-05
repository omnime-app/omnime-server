package com.jaeychoi.omnime.domain.admin.notice;

import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

/**
 * 실제 어댑터의 {@code COALESCE} 수정을 대역에서도 그대로 지킨다 — {@code null}은 "그대로 두기"다.
 * 여기서 전부 덮어쓰면 유스케이스 시험이 "실제 구현은 준 칸만 바꾸겠지"를 전제로 도는 것이 된다.
 *
 * <p>발행 여부로 거르지 않는 것도 대역이 함께 지킨다. 그것이 사용자용 저장소와 갈리는 지점이라,
 * 여기서 걸러 버리면 예약 공지를 다루는 시험이 애초에 성립하지 않는다.
 */
class InMemoryAdminNoticeRepository implements AdminNoticeRepository {

    private final Map<UUID, AdminNoticeDetail> stored = new LinkedHashMap<>();

    /** 유스케이스가 넘긴 페이지 요청. 그대로 흘려보내는지 보는 자리다. */
    private PageRequest lastPageRequest;

    void store(AdminNoticeDetail detail) {
        stored.put(detail.id(), detail);
    }

    PageRequest lastPageRequest() {
        return lastPageRequest;
    }

    boolean has(UUID noticeId) {
        return stored.containsKey(noticeId);
    }

    @Override
    public PageResult<AdminNoticeSummary> findPage(PageRequest pageRequest) {
        lastPageRequest = pageRequest;

        List<AdminNoticeSummary> ordered = stored.values().stream()
                .sorted(Comparator.comparing(AdminNoticeDetail::pinned)
                        .reversed()
                        .thenComparing(Comparator.comparing(AdminNoticeDetail::publishedAt)
                                .reversed()))
                .map(InMemoryAdminNoticeRepository::summarize)
                .toList();
        int from = Math.min(pageRequest.page() * pageRequest.size(), ordered.size());
        int to = Math.min(from + pageRequest.size(), ordered.size());
        return new PageResult<>(ordered.subList(from, to), pageRequest.page(), pageRequest.size(), ordered.size());
    }

    @Override
    public Optional<AdminNoticeDetail> findDetail(UUID noticeId) {
        return Optional.ofNullable(stored.get(noticeId));
    }

    @Override
    public AdminNoticeDetail insert(UUID noticeId, NoticeDraft draft) {
        AdminNoticeDetail inserted = new AdminNoticeDetail(
                noticeId,
                draft.title(),
                draft.content(),
                draft.pinned(),
                draft.publishedAt(),
                Instant.parse("2026-09-06T00:00:00Z"));
        stored.put(noticeId, inserted);
        return inserted;
    }

    @Override
    public Optional<AdminNoticeDetail> update(UUID noticeId, NoticeEdit edit) {
        AdminNoticeDetail before = stored.get(noticeId);
        if (before == null) {
            return Optional.empty();
        }
        AdminNoticeDetail after = new AdminNoticeDetail(
                before.id(),
                edit.title() == null ? before.title() : edit.title(),
                edit.content() == null ? before.content() : edit.content(),
                edit.pinned() == null ? before.pinned() : edit.pinned(),
                edit.publishedAt() == null ? before.publishedAt() : edit.publishedAt(),
                before.createdAt());
        stored.put(noticeId, after);
        return Optional.of(after);
    }

    @Override
    public boolean deleteById(UUID noticeId) {
        return stored.remove(noticeId) != null;
    }

    private static AdminNoticeSummary summarize(AdminNoticeDetail detail) {
        return new AdminNoticeSummary(
                detail.id(), detail.title(), detail.pinned(), detail.publishedAt(), detail.createdAt());
    }
}
