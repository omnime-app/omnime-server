package com.jaeychoi.omnime.infrastructure.persistence.calendarimport;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccountRepository;
import com.jaeychoi.omnime.domain.integration.connection.SecretCipher;

import lombok.RequiredArgsConstructor;

/**
 * {@link CalendarAccountRepository}의 JPA 어댑터. 쓰기는 {@link TransactionTemplate}으로 감싼다 — 이 어댑터는
 * 스프링 프록시 뒤가 아니라 도메인 포트로 노출된다.
 */
@RequiredArgsConstructor
final class JpaCalendarAccountRepository implements CalendarAccountRepository {

    private final CalendarImportAccountJpaRepository accounts;
    private final SecretCipher cipher;
    private final TransactionTemplate transactions;

    @Override
    public Optional<CalendarAccount> findByUserIdAndProviderKey(UUID userId, String providerKey) {
        return accounts.findByUserIdAndProviderKey(userId, providerKey).map(entity -> entity.toDomain(cipher));
    }

    @Override
    public List<CalendarAccount> findDue(Instant syncedBefore, int limit) {
        return accounts.findDue(syncedBefore, Pageable.ofSize(limit)).stream()
                .map(entity -> entity.toDomain(cipher))
                .toList();
    }

    @Override
    public boolean tryClaim(UUID id, Instant now, Instant until) {
        Integer claimed = transactions.execute(status -> accounts.claim(id, now, until));
        return claimed != null && claimed > 0;
    }

    @Override
    public void release(UUID id) {
        transactions.executeWithoutResult(status -> accounts.release(id));
    }

    @Override
    public CalendarAccount save(CalendarAccount account) {
        return transactions.execute(status -> accounts.saveAndFlush(CalendarImportAccountEntity.from(account, cipher))
                .toDomain(cipher));
    }

    @Override
    public Optional<CalendarAccount> markSynced(UUID id, Instant syncedAt) {
        return transactions.execute(status -> accounts.markSynced(id, syncedAt) == 0
                ? Optional.<CalendarAccount>empty()
                : accounts.findById(id).map(entity -> entity.toDomain(cipher)));
    }

    @Override
    public Optional<CalendarAccount> markNeedsReconnect(UUID id) {
        return transactions.execute(status -> accounts.markNeedsReconnect(id) == 0
                ? Optional.<CalendarAccount>empty()
                : accounts.findById(id).map(entity -> entity.toDomain(cipher)));
    }

    @Override
    public void deleteById(UUID id) {
        transactions.executeWithoutResult(status -> accounts.deleteRow(id));
    }

    @Override
    public void deleteAllByUserId(UUID userId) {
        transactions.executeWithoutResult(status -> accounts.deleteAllByUserIdRows(userId));
    }
}
