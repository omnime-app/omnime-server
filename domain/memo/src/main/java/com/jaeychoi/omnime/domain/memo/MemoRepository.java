package com.jaeychoi.omnime.domain.memo;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MemoRepository {

    /**
     * 가진 메모가 {@code limit}개보다 적을 때만 저장한다. 세는 것과 저장이 <b>한 번에</b> 일어나야 한다 — 따로 하면 동시에 쓴
     * 여러 장이 남은 한 자리를 함께 통과한다.
     *
     * @return 저장한 메모. 자리가 없으면 비어 있다
     */
    Optional<Memo> saveIfWithinLimit(Memo memo, int limit);

    /** 그 사람의 메모. 다른 사람의 것이면 없는 것과 같다. */
    Optional<Memo> findByIdAndUserId(UUID id, UUID userId);

    /**
     * 글과 쓴 시각을 바꾼다. 없는 메모를 되살리지 않는다 — 지운 뒤에 도착한 고침은 아무것도 만들지 않는다.
     *
     * @return 바꾼 메모. 그 사람의 메모가 없으면 비어 있다
     */
    Optional<Memo> update(UUID id, UUID userId, String text, Instant writtenAt);

    /** 그 사람의 메모 중 {@code ids}에 있는 것. 없거나 남의 것인 id는 빠진다. 차례는 정하지 않는다. */
    List<Memo> findAllByIdsAndUserId(List<UUID> ids, UUID userId);

    /**
     * {@code ids}가 <b>전부</b> 그 사람의 메모일 때만 한꺼번에 지우고 지운 메모를 돌려준다. 하나라도 없으면 아무것도 지우지 않고
     * 비어 있다. 확인과 지우기가 <b>한 번에</b> 일어나야 한다 — 따로 하면 두 기기가 같은 메모를 함께 가져간다.
     */
    Optional<List<Memo>> takeAll(List<UUID> ids, UUID userId);

    /** @return 지웠으면 참. 그 사람의 메모가 없으면 거짓이다 */
    boolean deleteByIdAndUserId(UUID id, UUID userId);

    /** 그 사람의 메모 중 {@code ids}에 있는 것을 지운다. 없거나 남의 것인 id는 건너뛴다. @return 지운 수 */
    int deleteAllByIdsAndUserId(List<UUID> ids, UUID userId);

    /**
     * 쓴 시각이 늦은 차례({@code writtenAt DESC, id DESC})로 {@code after} 다음부터 {@code limit}개. {@code after}가 없으면
     * 처음부터다.
     */
    List<Memo> findPage(UUID userId, MemoCursor after, int limit);

    long countByUserId(UUID userId);
}
