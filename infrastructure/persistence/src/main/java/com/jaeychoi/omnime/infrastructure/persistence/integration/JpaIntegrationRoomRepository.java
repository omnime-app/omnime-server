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
     *
     * <p><b>부모 연동 행을 먼저 잠근다.</b> 한 트랜잭션이어도 동시에 들어온 두 교체는 서로가 넣은 행을
     * 커밋 전이라 보지 못해 지우지도 못하고, 둘 다 커밋되면 두 선택이 합쳐져 방 수 상한을 넘는다.
     * 잠그면 같은 연동의 교체가 줄을 서고, 뒤에 선 쪽이 앞의 결과를 지운 뒤 자기 것을 넣는다.
     */
    @Override
    public void replaceAll(UUID connectionId, List<IntegrationRoom> selected) {
        transactions.executeWithoutResult(status -> {
            rooms.lockConnection(connectionId);
            rooms.deleteByConnectionId(connectionId);
            // 삭제를 먼저 반영하지 않으면 같은 방을 다시 고른 경우 유니크 제약에 걸린다.
            rooms.flush();
            rooms.saveAll(selected.stream()
                    .map(room -> IntegrationRoomEntity.from(connectionId, room))
                    .toList());
        });
    }
}
