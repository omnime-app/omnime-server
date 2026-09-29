package com.jaeychoi.omnime.infrastructure.persistence.memo;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.memo.Memo;
import com.jaeychoi.omnime.domain.memo.MemoCursor;
import com.jaeychoi.omnime.domain.memo.MemoRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * {@code @Transactional} 대신 {@link TransactionTemplate}를 쓴다. 애너테이션은 프록시를 요구해서 이 클래스가 {@code final}일
 * 수 없게 만든다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaMemoRepository implements MemoRepository {

    /**
     * 자문 잠금의 이름 공간. 해석 한도의 잠금({@code 20260904})과 키가 겹치지 않게 따로 둔다. 값 자체에 뜻은 없고 이 저장소
     * 안에서 유일하기만 하면 된다.
     */
    static final int MEMO_COUNT_LOCK_NAMESPACE = 20260928;

    private final MemoJpaRepository memos;

    private final TransactionTemplate transactions;

    /**
     * 세는 것과 넣는 것을 한 트랜잭션에 넣고 그 앞에 사용자별 자문 잠금을 건다. READ COMMITTED에서는 서로의 커밋 전 INSERT가
     * 보이지 않으므로 잠금 없이 "세고 나서 넣는다"를 겹치면 모두가 같은 개수를 보고 함께 통과한다. 잠그는 범위는 사용자 하나라
     * 다른 사람은 서로 기다리지 않는다.
     */
    @Override
    public Optional<Memo> saveIfWithinLimit(Memo memo, int limit) {
        return transactions.execute(status -> {
            memos.lockMemoCount(MEMO_COUNT_LOCK_NAMESPACE, memo.userId().hashCode());
            if (memos.countByUserId(memo.userId()) >= limit) {
                return Optional.empty();
            }
            return Optional.of(memos.saveAndFlush(MemoEntity.from(memo)).toDomain());
        });
    }

    @Override
    public Optional<Memo> findByIdAndUserId(UUID id, UUID userId) {
        return memos.findByIdAndUserId(id, userId).map(MemoEntity::toDomain);
    }

    /** 읽은 행을 고친다. 없으면 만들지 않는다 — {@code save}로 덮으면 지운 메모가 되살아난다. */
    @Override
    public Optional<Memo> update(UUID id, UUID userId, String text, Instant writtenAt) {
        return transactions.execute(
                status -> memos.findByIdAndUserId(id, userId).map(entity -> {
                    entity.edit(text, writtenAt.atOffset(ZoneOffset.UTC));
                    memos.flush();
                    return entity.toDomain();
                }));
    }

    @Override
    public boolean deleteByIdAndUserId(UUID id, UUID userId) {
        Integer deleted = transactions.execute(status -> memos.deleteOwned(id, userId));
        return deleted != null && deleted > 0;
    }

    @Override
    public int deleteAllByIdsAndUserId(List<UUID> ids, UUID userId) {
        if (ids.isEmpty()) {
            return 0;
        }
        Integer deleted = transactions.execute(status -> memos.deleteOwnedIn(ids, userId));
        return deleted == null ? 0 : deleted;
    }

    @Override
    public List<Memo> findAllByIdsAndUserId(List<UUID> ids, UUID userId) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return memos.findAllByIdInAndUserId(ids, userId).stream()
                .map(MemoEntity::toDomain)
                .toList();
    }

    /**
     * 메모 칸 잠금(개수 한도와 같은 자문 잠금) 안에서 읽고 지운다. 같은 사람이 두 기기에서 같은 메모를 동시에 보내면 뒤에 온 쪽은
     * 앞의 트랜잭션이 끝날 때까지 기다렸다가 이미 빠진 메모를 보고 비어 돌아간다 — 두 요청이 같은 메모를 함께 가져가지 않는다.
     *
     * <p>부르는 쪽이 트랜잭션을 열어 두었으면 그 안에 들어간다. 요청 저장이 실패해 그 트랜잭션이 되돌려지면 지운 메모도 함께
     * 돌아온다 — id·글·쓴 시각이 그대로다.
     */
    @Override
    public Optional<List<Memo>> takeAll(List<UUID> ids, UUID userId) {
        if (ids.isEmpty()) {
            return Optional.of(List.of());
        }
        return transactions.execute(status -> {
            memos.lockMemoCount(MEMO_COUNT_LOCK_NAMESPACE, userId.hashCode());
            List<MemoEntity> found = memos.findAllByIdInAndUserId(ids, userId);
            if (found.size() != ids.size()) {
                return Optional.empty();
            }
            memos.deleteOwnedIn(ids, userId);
            return Optional.of(found.stream().map(MemoEntity::toDomain).toList());
        });
    }

    @Override
    public List<Memo> findPage(UUID userId, MemoCursor after, int limit) {
        List<MemoEntity> found = after == null
                ? memos.findFirstPage(userId, limit)
                : memos.findPageAfter(userId, after.writtenAt().atOffset(ZoneOffset.UTC), after.id(), limit);
        return found.stream().map(MemoEntity::toDomain).toList();
    }

    @Override
    public long countByUserId(UUID userId) {
        return memos.countByUserId(userId);
    }
}
