package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.Optional;
import java.util.UUID;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentity;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentityRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 포트 구현은 {@code final}이라 {@code @Transactional} 프록시를 쓸 수 없으므로
 * {@link TransactionTemplate}으로 명시한다. 넣기와 되읽기가 한 트랜잭션이어야 겹친 첫 요청 중 진 쪽이
 * 이긴 값을 그대로 읽어 간다.
 *
 * <p>CALENDAR-TABLES-LEGACY: 서명 비밀값을 calendar_sync_identities에 둔다 — A2에서 새 캘린더 표로 옮기고 B에서 지운다(calendar-tables-redesign-2026-10-26).
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaCalendarSyncIdentityRepository implements CalendarSyncIdentityRepository {

    private final CalendarSyncIdentityJpaRepository identities;
    private final TransactionTemplate transactions;

    @Override
    public Optional<CalendarSyncIdentity> findByUserId(UUID userId) {
        return identities.findById(userId).map(CalendarSyncIdentityEntity::toDomain);
    }

    /**
     * 넣고 나서 되읽는다. 넣은 값을 그대로 돌려주면 충돌해서 들어가지 않은 경우에 서버에 없는 비밀값을
     * 내주게 된다 — 그것으로 서명한 미러는 다음 동기화에서 남의 것으로 보인다.
     */
    /** 없는 행을 지우는 것은 실패가 아니므로 {@code deleteById} 대신 존재를 묻지 않는 삭제를 쓴다. */
    @Override
    public void deleteByUserId(UUID userId) {
        transactions.executeWithoutResult(status -> identities.deleteByUserId(userId));
    }

    @Override
    public CalendarSyncIdentity insertIfAbsent(CalendarSyncIdentity identity) {
        return transactions.execute(status -> {
            identities.insertIfAbsent(identity.userId(), identity.secret());
            return identities
                    .findById(identity.userId())
                    .map(CalendarSyncIdentityEntity::toDomain)
                    // 비밀값은 메시지에 넣지 않는다. 계정만으로 어느 행인지 특정된다.
                    .orElseThrow(() -> new IllegalStateException(
                            "Calendar sync identity is missing right after insert for user " + identity.userId()));
        });
    }
}
