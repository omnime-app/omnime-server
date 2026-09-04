package com.jaeychoi.omnime.infrastructure.persistence.notification;

import java.util.List;
import java.util.UUID;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.notification.DeviceToken;
import com.jaeychoi.omnime.domain.notification.DeviceTokenRepository;
import com.jaeychoi.omnime.domain.notification.PushProvider;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 포트 구현은 {@code final}이라 {@code @Transactional} 프록시를 쓸 수 없으므로
 * {@link TransactionTemplate}으로 명시한다. 넣기와 되읽기가 한 트랜잭션이어야, 충돌해서 갱신으로
 * 빠진 경우에도 실제로 저장된 행(특히 id)을 돌려줄 수 있다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaDeviceTokenRepository implements DeviceTokenRepository {

    private final PushDeviceTokenJpaRepository deviceTokens;
    private final TransactionTemplate transactions;

    @Override
    public DeviceToken register(DeviceToken deviceToken) {
        return transactions.execute(status -> {
            deviceTokens.upsert(
                    deviceToken.id(),
                    deviceToken.userId(),
                    deviceToken.token(),
                    deviceToken.platform().name(),
                    deviceToken.provider().name(),
                    deviceToken.environment().name(),
                    deviceToken.lastSeenAt());
            return deviceTokens
                    .findByProviderAndToken(deviceToken.provider(), deviceToken.token())
                    .map(PushDeviceTokenEntity::toDomain)
                    // 토큰 값은 메시지에 넣지 않는다. 사용자만으로 어느 등록인지 좁혀진다.
                    .orElseThrow(() -> new IllegalStateException(
                            "Device token is missing right after upsert for user " + deviceToken.userId()));
        });
    }

    @Override
    public List<DeviceToken> findAllByUserIdAndProvider(UUID userId, PushProvider provider) {
        return deviceTokens.findAllByUserIdAndProviderOrderByLastSeenAtDesc(userId, provider).stream()
                .map(PushDeviceTokenEntity::toDomain)
                .toList();
    }

    @Override
    public void deleteByUserIdAndProviderAndToken(UUID userId, PushProvider provider, String token) {
        transactions.executeWithoutResult(
                status -> deviceTokens.deleteByUserIdAndProviderAndToken(userId, provider, token));
    }

    @Override
    public void deleteByProviderAndToken(PushProvider provider, String token) {
        transactions.executeWithoutResult(status -> deviceTokens.deleteByProviderAndToken(provider, token));
    }

    @Override
    public void deleteAllByUserId(UUID userId) {
        transactions.executeWithoutResult(status -> deviceTokens.deleteAllByUserId(userId));
    }
}
