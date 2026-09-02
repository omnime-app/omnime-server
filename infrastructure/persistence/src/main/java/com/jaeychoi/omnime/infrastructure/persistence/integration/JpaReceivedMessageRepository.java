package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;

import com.jaeychoi.omnime.domain.integration.message.ReceivedMessage;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessageRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 멱등성의 판정은 {@code (connection_id, external_message_id)} 유니크 제약이 한다.
 *
 * <p>미리 보는 검사만으로는 서지 않는다 — 제공자가 같은 이벤트를 두 번 보내고 그 둘이 동시에 처리되면
 * 검사를 둘 다 통과한다. 그래서 삽입이 제약에 걸린 것을 <b>정상적인 결과</b>로 다루고 빈 값을 돌려준다.
 *
 * <p>저장이 선별 관문 뒤로 옮겨 가면서 이 자리가 재전송을 막는 유일한 지점이 됐다. 값싼 사전 검사는
 * 그대로 두지만 이제는 최적화일 뿐이고, 보증은 제약이 한다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaReceivedMessageRepository implements ReceivedMessageRepository {

    private final ReceivedMessageJpaRepository messages;

    private static final String UNIQUE_VIOLATION = "23505";

    @Override
    public Optional<ReceivedMessage> findById(UUID id) {
        return messages.findById(id).map(ReceivedMessageEntity::toDomain);
    }

    @Override
    public Optional<ReceivedMessage> saveIfAbsent(ReceivedMessage message) {
        if (messages.existsByConnectionIdAndExternalMessageId(message.connectionId(), message.externalMessageId())) {
            return Optional.empty();
        }
        try {
            return Optional.of(
                    messages.saveAndFlush(ReceivedMessageEntity.from(message)).toDomain());
        } catch (DataIntegrityViolationException violation) {
            // 같은 이벤트가 동시에 두 번 들어왔다면 먼저 들어간 쪽이 이겼고 잃은 것은 없다.
            // 그 밖의 무결성 위반 — 길이 초과, 판정하는 사이 연동이 끊겨 생긴 외래 키 위반 — 까지
            // 여기서 삼키면 메시지가 로그 한 줄 없이 사라진다.
            if (!isUniqueViolation(violation)) {
                throw violation;
            }
            return Optional.empty();
        }
    }

    /** Postgres의 unique_violation. 예외 타입만으로는 무엇을 어겼는지 갈리지 않는다. */
    private static boolean isUniqueViolation(Throwable violation) {
        for (Throwable cause = violation; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && UNIQUE_VIOLATION.equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
