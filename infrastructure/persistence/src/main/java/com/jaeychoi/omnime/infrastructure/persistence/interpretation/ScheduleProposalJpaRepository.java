package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

interface ScheduleProposalJpaRepository extends JpaRepository<ScheduleProposalEntity, UUID> {

    /** 모임을 고른 개인 제안({@code asked_team_id})이 지운 모임을 가리키지 않는다. 별칭 {@code p}. */
    String NOT_ASKED_INTO_DELETED_TEAM = "(p.askedTeamId IS NULL OR NOT EXISTS (SELECT 1 FROM TeamStateEntity dt"
            + " WHERE dt.id = p.askedTeamId AND dt.deletedAt IS NOT NULL))";

    /** 개인 제안만. 모임 제안의 user_id는 연동한 모임장이라 개인 경로로 닿으면 안 된다. */
    Optional<ScheduleProposalEntity> findByIdAndUserIdAndTeamIdIsNull(UUID id, UUID userId);

    /**
     * 결정을 뒤집는 조건부 UPDATE. 기대한 상태일 때만 고치므로 <b>고친 행 수가 곧 이겼는지</b>다.
     *
     * <p>읽고 나서 쓰면 여덟 갈래가 같은 {@code PENDING}을 읽고 여덟 번 수락한다 -- 실제로 한 제안이
     * 확정 일정 여덟 줄을 남겼다. 판정은 애플리케이션이 아니라 DB가 해야 한다.
     *
     * <p>소유자를 함께 보는 이유는 남의 제안을 뒤집지 못하게 하기 위해서다. 조회에서 한 번 걸렀어도
     * 실제로 쓰는 문장이 스스로 확인해야 한다.
     *
     * <p>{@code @Transactional}이 붙는 이유는 {@code @Modifying} 질의가 트랜잭션을 요구하기
     * 때문이다. 원자성을 위해서가 아니다 -- 잃어버린 갱신을 막는 것은 {@code WHERE}의 상태 비교다.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE ScheduleProposalEntity p
               SET p.status = :next
             WHERE p.id = :id AND p.userId = :userId AND p.teamId IS NULL AND p.status = :expected
            """)
    int compareAndSetStatus(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("expected") String expected,
            @Param("next") String next);

    /**
     * 대기 중인 제안을 고쳐서 수락한 것으로 옮긴다. {@code accepted_edited}는 엔티티에 없는 칸이라(도메인 모델에 없다) 네이티브로
     * 적는다 — 엔티티를 저장하는 길이 이 칸을 모르므로 덮어쓰지도 않는다. 정해진 시각은 트리거가 찍는다.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    """
                    UPDATE interpretations
                       SET status = 'ACCEPTED', accepted_edited = TRUE
                     WHERE id = :id AND user_id = :userId AND team_id IS NULL AND status = 'PENDING'
                    """,
            nativeQuery = true)
    int acceptEdited(@Param("id") UUID id, @Param("userId") UUID userId);

    /** 대기 중인 제안을 고쳐졌다고 옮기고 고친 제안을 적는다. 대기일 때만 고치므로 0행이면 그사이 다른 상태가 됐다. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE ScheduleProposalEntity p
               SET p.status = 'CORRECTED', p.correctedById = :correctedById
             WHERE p.id = :id AND p.userId = :userId AND p.teamId IS NULL AND p.status = 'PENDING'
            """)
    int markCorrected(@Param("id") UUID id, @Param("userId") UUID userId, @Param("correctedById") UUID correctedById);

    /**
     * 대화의 한 턴이 대기 카드를 닫는다. 거절과 닫은 요청을 한 문장으로 적으므로 한쪽만 남지 않고, 대기일 때만 고치므로 0행이면 그사이
     * 사용자가 정했다.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE ScheduleProposalEntity p
               SET p.status = 'REJECTED', p.dismissedByRequestId = :requestId
             WHERE p.id = :id AND p.userId = :userId AND p.teamId IS NULL AND p.status = 'PENDING'
            """)
    int markDismissed(@Param("id") UUID id, @Param("userId") UUID userId, @Param("requestId") UUID requestId);

    /**
     * 요청 여럿이 닫은 카드의 (닫은 요청, 제안 id, 제목) — 본문 전체가 아니라 그릴 칸만 읽는다. id가 UUIDv7이라 id 순서가 만든 차례다.
     */
    @Query(
            """
            SELECT p.dismissedByRequestId, p.id, p.proposedTitleEnc FROM ScheduleProposalEntity p
             WHERE p.userId = :userId AND p.teamId IS NULL AND p.dismissedByRequestId IN :requestIds
             ORDER BY p.id
            """)
    List<Object[]> findDismissedBy(@Param("userId") UUID userId, @Param("requestIds") Collection<UUID> requestIds);

    /**
     * 묶음이 없는 제안에만 묶음을 씌운다. 조건부라 동시에 온 둘이 서로 다른 묶음을 씌우지 않는다. 모임 연동 방의 제안도 그 주인(연동한
     * 사람)이면 묶는다 — 한 묶음에서 나온 모임 제안들이 한 요청의 것으로 보이게(에이전트가 도구 호출마다 따로 남긴다).
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE ScheduleProposalEntity p
               SET p.groupId = :groupId
             WHERE p.id = :id AND p.userId = :userId AND p.groupId IS NULL
            """)
    int assignGroupIfAbsent(@Param("id") UUID id, @Param("userId") UUID userId, @Param("groupId") UUID groupId);

    /**
     * <b>지운 모임에 넣으려던 개인 제안은 빠진다</b>(재설계 PR-D에서 넘어온 것, PR-E) — 예전에는 모임을 완전히 지우면 CASCADE로 함께 사라졌다. 이제
     * 모임은 지움 표시로 남아 제안도 남는다 — 받은함·Omni(대기 제안 읽기)가 이 목록을 읽으므로 여기서 거른다. 응답 모양은 그대로다.
     *
     * <p><b>{@code createdAt}만으로는 차례가 정해지지 않는다.</b> 값을 DB {@code NOW()}가 채우는데
     * 그것은 트랜잭션 시작 시각이라, 한 입력에서 나온 제안들을 한 트랜잭션에 저장하면 전부 같은 값이
     * 된다. id는 UUIDv7이라 그 자체가 생성 순서다.
     */
    @Query("SELECT p FROM ScheduleProposalEntity p WHERE p.userId = :userId AND p.teamId IS NULL AND p.status = :status"
            + " AND " + NOT_ASKED_INTO_DELETED_TEAM
            + " ORDER BY p.createdAt DESC, p.id DESC")
    List<ScheduleProposalEntity> findByUserIdAndStatusOrderByCreatedAtDesc(
            @Param("userId") UUID userId, @Param("status") String status);

    List<ScheduleProposalEntity> findByUserIdAndTeamIdIsNullAndIdIn(UUID userId, Collection<UUID> ids);

    List<ScheduleProposalEntity> findByUserIdAndTeamIdIsNullAndGroupIdIn(UUID userId, Collection<UUID> groupIds);

    @Query(
            """
            SELECT p.groupId, COUNT(p) FROM ScheduleProposalEntity p
             WHERE p.userId = :userId AND p.teamId IS NULL AND p.groupId IN :groupIds
             GROUP BY p.groupId
            """)
    List<Object[]> countByGroupId(@Param("userId") UUID userId, @Param("groupIds") Collection<UUID> groupIds);

    // ---- 모임 제안 ----

    @Query("SELECT p FROM ScheduleProposalEntity p WHERE p.teamId IN :teamIds AND p.status = 'PENDING' "
            + "ORDER BY p.createdAt DESC, p.id DESC")
    List<ScheduleProposalEntity> findPendingByTeamIds(@Param("teamIds") Collection<UUID> teamIds);

    Optional<ScheduleProposalEntity> findByIdAndTeamId(UUID id, UUID teamId);

    List<ScheduleProposalEntity> findByTeamIdAndGroupId(UUID teamId, UUID groupId);

    /** 모임 제안 하나를 잠근다. 두 멤버가 동시에 처리하면 뒤의 사람이 여기서 기다린다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM ScheduleProposalEntity p WHERE p.id = :id AND p.teamId = :teamId")
    Optional<ScheduleProposalEntity> lockByIdAndTeamId(@Param("id") UUID id, @Param("teamId") UUID teamId);

    /** 기다리는 모임 제안만 처리한 상태로 옮긴다. 0행이면 그사이 다른 멤버가 처리했다. 정해진 시각은 트리거가 찍는다. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE ScheduleProposalEntity p
               SET p.status = :next, p.resolvedBy = :resolvedBy
             WHERE p.id = :id AND p.teamId = :teamId AND p.status = 'PENDING'
            """)
    int resolveTeamProposal(
            @Param("id") UUID id,
            @Param("teamId") UUID teamId,
            @Param("next") String next,
            @Param("resolvedBy") UUID resolvedBy);

    /** AI 대화에서 이 모임을 골라 이 사람이 요청한 제안 하나를 잠근다. 같은 카드를 두 기기에서 누르면 뒤의 것이 여기서 기다린다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM ScheduleProposalEntity p WHERE p.id = :id AND p.askedTeamId = :teamId AND p.userId = :userId")
    Optional<ScheduleProposalEntity> lockByIdAndAskedTeamId(
            @Param("id") UUID id, @Param("teamId") UUID teamId, @Param("userId") UUID userId);

    /** 기다리는 요청한 모임 제안만 처리한 상태로 옮긴다. 처리한 사람은 요청한 사람이다. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
            UPDATE ScheduleProposalEntity p
               SET p.status = :next, p.resolvedBy = :userId
             WHERE p.id = :id AND p.askedTeamId = :teamId AND p.userId = :userId AND p.status = 'PENDING'
            """)
    int resolveAskedTeamProposal(
            @Param("id") UUID id,
            @Param("teamId") UUID teamId,
            @Param("userId") UUID userId,
            @Param("next") String next);
}
