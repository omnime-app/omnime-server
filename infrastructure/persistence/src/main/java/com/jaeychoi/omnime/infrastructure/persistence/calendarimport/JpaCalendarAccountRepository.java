package com.jaeychoi.omnime.infrastructure.persistence.calendarimport;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
    public Map<String, String> findSkippedEvents(UUID accountId) {
        Map<String, String> skipped = new LinkedHashMap<>();
        for (Object[] row : accounts.findSkippedEvents(accountId)) {
            skipped.put((String) row[0], (String) row[1]);
        }
        return skipped;
    }

    /**
     * 지우고 다시 넣는다. 한 계정의 목록은 많아야 수백 줄이고 계정 하나를 둘이 동시에 맞추지 않으므로
     * (동기화 집기) 서로의 쓰기와 부딪힐 일이 없다.
     */
    @Override
    public void replaceSkippedEvents(UUID accountId, Map<String, String> skipped) {
        transactions.executeWithoutResult(status -> {
            accounts.deleteSkippedEvents(accountId);
            skipped.forEach((eventId, version) -> accounts.insertSkippedEvent(accountId, eventId, version));
        });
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
