package com.jaeychoi.omnime.domain.team;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 모임 하나. 모임장은 여기 적지 않는다 — 멤버 줄의 자리({@link TeamMember#role()})가 하나뿐인 출처다.
 *
 * <p>이름·설명은 사용자가 쓴 글이라 저장소가 잠가 둔다. 여기서는 평문이다.
 *
 * <p>상태를 바꾸는 일(고치기·삭제·되살리기)은 모두 {@code version}을 올린다 — 모임장이 고치는 사이 모임이 삭제되었으면 고치기가
 * 충돌로 끝난다.
 *
 * <p><b>보이는 모임은 지우지 않았고 운영자가 숨기지 않은 모임이다</b>({@link #isVisible}). 저장소는 보이지 않는 모임을 없는 모임으로 읽는다 —
 * 정리 작업만 숨긴 삭제 대기 모임도 집는다(재설계 PR-D, 설계 6절·8절).
 *
 * @param archivedAt 끝남이 된 시각. 삭제 대기에서 되살릴 때 돌아갈 상태가 이것으로 갈린다
 * @param moderatedHiddenAt 운영자가 숨긴 때. 숨기고 푸는 일은 운영 콘솔이 한다
 * @param deletedAt 정리 작업이 지운 때(지움 표시 — 행은 남고 이름·설명·사진은 비운다). 되살리는 길은 없다
 */
public record Team(
        UUID id,
        String name,
        String description,
        UUID imageAssetId,
        String color,
        TeamVisibility visibility,
        JoinPolicy joinPolicy,
        Instant endsAt,
        EndPolicy endPolicy,
        TeamStatus status,
        Instant archivedAt,
        Instant deleteRequestedAt,
        Instant createdAt,
        Instant updatedAt,
        long version,
        Instant moderatedHiddenAt,
        Instant deletedAt) {

    /** 삭제 대기에서 되살릴 수 있는 기간. 이 기간이 지나면 완전 삭제한다. */
    public static final Duration RESTORE_WINDOW = Duration.ofDays(7);

    public static Team create(TeamDraft draft, Instant now) {
        return new Team(
                UuidV7.generate(now),
                draft.name(),
                draft.description(),
                draft.imageAssetId(),
                draft.color(),
                draft.visibility(),
                draft.joinPolicy(),
                draft.endsAt(),
                draft.endPolicy(),
                TeamStatus.ACTIVE,
                null,
                null,
                now,
                now,
                0,
                null,
                null);
    }

    public Team edited(TeamDraft draft, Instant now) {
        return new Team(
                id,
                draft.name(),
                draft.description(),
                draft.imageAssetId(),
                draft.color(),
                draft.visibility(),
                draft.joinPolicy(),
                draft.endsAt(),
                draft.endPolicy(),
                status,
                archivedAt,
                deleteRequestedAt,
                createdAt,
                now,
                version + 1,
                moderatedHiddenAt,
                deletedAt);
    }

    /** 완전 삭제할 시각 = 삭제 요청 + {@link #RESTORE_WINDOW}. 삭제 대기일 때만 있다(셈한 값 — 따로 적지 않는다). */
    public Instant purgeAt() {
        return deleteRequestedAt == null ? null : deleteRequestedAt.plus(RESTORE_WINDOW);
    }

    /** 지우지 않았고 운영자가 숨기지 않았다 — 앱과 Omni가 볼 수 있는 모임. */
    public boolean isVisible() {
        return deletedAt == null && moderatedHiddenAt == null;
    }

    /** 삭제 대기로. 끝남이었다면 {@code archivedAt}을 남겨 되살릴 때 끝남으로 돌아가게 한다. */
    public Team markedForDeletion(Instant now) {
        return withStatus(TeamStatus.PENDING_DELETE, archivedAt, now, now);
    }

    /**
     * 끝나는 날이 되었다 — 끝나면이 보관이면 끝남(보기만), 삭제면 삭제 대기로 간다. 끝나는 날 작업만 부른다.
     *
     * @throws IllegalStateException 끝나는 날이 없는 모임이다
     */
    public Team ended(Instant now) {
        if (endPolicy == null) {
            throw new IllegalStateException("team " + id + " has no end policy");
        }
        return endPolicy == EndPolicy.DELETE ? markedForDeletion(now) : withStatus(TeamStatus.ARCHIVED, now, null, now);
    }

    /** 진행 중이고 끝나는 날까지 {@code lead}보다 덜 남았지만 아직 끝나지 않았다 — 곧 끝남을 알릴 때다. */
    public boolean endingSoonAt(Instant now, Duration lead) {
        return isActive() && endsAt != null && now.isBefore(endsAt) && !now.isBefore(endsAt.minus(lead));
    }

    /** 진행 중이고 끝나는 날이 되었거나 지났다. */
    public boolean endReachedAt(Instant now) {
        return isActive() && endsAt != null && !now.isBefore(endsAt);
    }

    /** 지우지 않은 삭제 대기이고 완전 삭제할 시각이 되었거나 지났다. 운영자 숨김과 상관없다(설계 8절). */
    public boolean purgeDueAt(Instant now) {
        return isPendingDelete() && deletedAt == null && purgeAt() != null && !now.isBefore(purgeAt());
    }

    /** 삭제 대기 전의 상태로 — 끝난 적이 있으면 끝남, 아니면 진행. */
    public Team restored(Instant now) {
        return withStatus(archivedAt == null ? TeamStatus.ACTIVE : TeamStatus.ARCHIVED, archivedAt, null, now);
    }

    /** 삭제 대기이고 아직 완전 삭제할 시각 전이다. */
    public boolean restorableAt(Instant now) {
        return status == TeamStatus.PENDING_DELETE && deletedAt == null && purgeAt() != null && now.isBefore(purgeAt());
    }

    public boolean isActive() {
        return status == TeamStatus.ACTIVE;
    }

    public boolean isPendingDelete() {
        return status == TeamStatus.PENDING_DELETE;
    }

    private Team withStatus(TeamStatus next, Instant archived, Instant deleteRequested, Instant now) {
        return new Team(
                id,
                name,
                description,
                imageAssetId,
                color,
                visibility,
                joinPolicy,
                endsAt,
                endPolicy,
                next,
                archived,
                deleteRequested,
                createdAt,
                now,
                version + 1,
                moderatedHiddenAt,
                deletedAt);
    }
}
