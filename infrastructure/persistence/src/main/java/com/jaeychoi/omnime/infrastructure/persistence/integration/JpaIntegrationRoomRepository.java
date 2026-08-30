package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.List;
import java.util.UUID;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 선택 저장은 지우고 다시 넣는 것이다. 남은 것과 새로 온 것을 비교해 부분 갱신하면 {@code (connection_id,
 * external_room_id)} 유니크 제약과 부딪히는 순서를 손으로 관리해야 한다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaIntegrationRoomRepository implements IntegrationRoomRepository {

    private final IntegrationRoomJpaRepository rooms;
    private final TransactionTemplate transactions;

    @Override
    public List<IntegrationRoom> findAllByConnectionId(UUID connectionId) {
        return rooms.findByConnectionIdOrderByNameAsc(connectionId).stream()
                .map(IntegrationRoomEntity::toDomain)
                .toList();
    }

    /**
     * 삭제와 삽입이 한 트랜잭션 안에서 끝나야 한다. 나뉘면 그 사이에 조회한 요청이 "고른 방이 하나도
     * 없다"를 보게 된다. 포트 구현은 {@code final}이라 {@code @Transactional} 프록시를 쓸 수 없으므로
     * {@link TransactionTemplate}으로 명시한다.
     */
    @Override
    public void replaceAll(UUID connectionId, List<IntegrationRoom> selected) {
        transactions.executeWithoutResult(status -> {
            rooms.deleteByConnectionId(connectionId);
            // 삭제를 먼저 반영하지 않으면 같은 방을 다시 고른 경우 유니크 제약에 걸린다.
            rooms.flush();
            rooms.saveAll(selected.stream()
                    .map(room -> IntegrationRoomEntity.from(connectionId, room))
                    .toList());
        });
    }
}
