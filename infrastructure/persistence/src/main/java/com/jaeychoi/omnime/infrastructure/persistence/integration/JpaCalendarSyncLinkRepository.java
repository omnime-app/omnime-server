package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLink;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 쓰기는 트랜잭션 하나 안에서 끝난다. 나뉘면 앱이 올린 묶음의 절반만 반영된 상태가 남고, 앱은 다음
 * 대조에서 그것을 "이미 맞춰진 것"으로 읽는다. 포트 구현은 {@code final}이라 {@code @Transactional}
 * 프록시를 쓸 수 없으므로 {@link TransactionTemplate}으로 명시한다.
 *
 * <p>CALENDAR-TABLES-LEGACY: 이음을 calendar_sync_links에 둔다 — A2에서 새 캘린더 표로 옮기고 B에서 지운다(calendar-tables-redesign-2026-10-26).
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaCalendarSyncLinkRepository implements CalendarSyncLinkRepository {

    private final CalendarSyncLinkJpaRepository links;
    private final TransactionTemplate transactions;

    @Override
    public List<CalendarSyncLink> findAllByUserIdAndProviderKey(UUID userId, String providerKey) {
        return links.findByUserIdAndProviderKeyOrderByExternalEventIdAsc(userId, providerKey).stream()
                .map(CalendarSyncLinkEntity::toDomain)
                .toList();
    }

    /**
     * 한 문장씩 보낸다. 여러 행을 한 INSERT에 담으면 같은 요청 안에 같은 외부 일정이 두 번 들어왔을 때
     * PostgreSQL이 "한 행을 두 번 갱신할 수 없다"로 문장 전체를 거절한다. 앱이 중복을 보내는 것은
     * 요청을 통째로 버릴 만한 일이 아니라 마지막 값이 남으면 되는 일이다. 3개월 창의 건수는 작다.
     */
    @Override
    public void upsertAll(Collection<CalendarSyncLink> incoming) {
        if (incoming.isEmpty()) {
            return;
        }
        transactions.executeWithoutResult(status -> incoming.forEach(link -> links.upsert(
                link.id(),
                link.userId(),
                link.providerKey(),
                link.connectionId(),
                link.externalCalendarId(),
                link.externalEventId(),
                link.scheduleId(),
                link.remoteVersion(),
                link.remoteUpdatedAt(),
                link.lastSyncedAt())));
    }

    @Override
    public void deleteAllByUserIdAndIdIn(UUID userId, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return;
        }
        transactions.executeWithoutResult(status -> links.deleteAllByUserIdAndIdIn(userId, ids));
    }

    @Override
    public void deleteAllByUserIdAndProviderKey(UUID userId, String providerKey) {
        transactions.executeWithoutResult(status -> links.deleteAllByUserIdAndProviderKey(userId, providerKey));
    }

    @Override
    public void deleteAllByUserId(UUID userId) {
        transactions.executeWithoutResult(status -> links.deleteAllByUserId(userId));
    }
}
