package com.jaeychoi.omnime.domain.user.account;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.withdrawal.WithdrawalFeedback;

public interface UserRepository {

    Optional<User> findById(UUID userId);

    Optional<User> findBySocial(SocialProvider provider, String subject);

    /**
     * 이 소셜 신원의 계정이 탈퇴 표시만 남은 채 아직 익명화되지 않았으면 돌려준다. 유예 기간 안인지는
     * 부르는 쪽이 판단한다.
     */
    Optional<WithdrawnUser> findWithdrawnBySocial(SocialProvider provider, String subject);

    Optional<WithdrawnUser> findWithdrawnById(UUID userId);

    /**
     * 사람들의 프로필 사진(사용자 id → 자산 id). <b>살아 있는 사람만</b> — 탈퇴하는 순간 남에게 사진이 보이지 않아야 하므로
     * 탈퇴 표시가 있는 사람은 유예 중이어도 빠진다(기획 2026-10-04). 사진이 없는 사람도 빠진다.
     */
    Map<UUID, UUID> profilePhotosOf(Collection<UUID> userIds);

    /**
     * {@code userId} 를 뺀 나머지 사용자 중에 이 닉네임을 쓰는 사람이 있는지. 대소문자와 유니코드
     * 정규화 차이를 무시하고 비교한다 — 판정 기준은 {@code ux_users_nickname} 인덱스의 표현식이다.
     *
     * <p>자기 자신을 빼는 이유는 "지금 쓰는 이름으로 바꾸기"가 충돌이 아니기 때문이다. 아직 저장되지
     * 않은 사용자의 id를 넘기면 그냥 전체 조회가 된다.
     */
    boolean existsOtherUserWithNickname(Nickname nickname, UUID userId);

    /** 이 사용자가 로그인에 쓰는 소셜 신원. 가입 경로가 소셜 하나뿐이라 사용자당 최대 한 건이다. */
    Optional<SocialIdentity> findIdentityByUserId(UUID userId);

    /** 사용자와 소셜 신원을 함께 저장한다. 둘 중 하나만 남는 상태를 만들지 않는다. */
    User register(User user, SocialIdentity identity);

    /** 이미 존재하는 사용자의 변경 사항을 저장한다. */
    User save(User user);

    /**
     * 탈퇴 표시를 남긴다. <b>행을 지우지 않고 닉네임과 소셜 신원도 그대로 둔다</b> — 유예 기간 동안 같은
     * 소셜 계정으로 새로 가입하지 못하게 막고(무료 한도를 탈퇴·재가입으로 되돌리는 것을 막는다), 그 안에
     * 다시 로그인하면 되돌릴 것 없이 복구한다. 개인정보는 유예가 끝난 뒤 익명화 작업이 지운다.
     *
     * <p>이미 없는 사용자에 대해서는 조용히 아무 일도 하지 않는다. 존재 확인은 호출하는 유스케이스가
     * 먼저 한다.
     */
    void softDeleteById(UUID userId, Instant deletedAt);

    /**
     * 탈퇴 표시와 탈퇴 사유를 <b>한 트랜잭션에</b> 남긴다. 사유는 표시가 실제로 남았을 때만 남는다 — 이미 탈퇴한 행이면 둘 다 하지
     * 않는다. 사유 줄의 가입 후 일수는 저장소가 가입 시각에서 센다.
     */
    void softDeleteById(UUID userId, Instant deletedAt, WithdrawalFeedback feedback);

    /**
     * 탈퇴 표시를 걷는다. 살아 있거나 이미 익명화된 계정이면 아무것도 하지 않고 {@code false}다. 되살렸으면 같은 트랜잭션에서 이번 탈퇴의
     * 사유 줄(아직 복구 시각이 없는 가장 최근 줄)에 {@code restoredAt}을 적는다. 사유 없이 탈퇴했으면 적을 줄이 없다.
     */
    boolean restore(UUID userId, Instant restoredAt);

    /**
     * 유예가 끝났는데 아직 익명화되지 않은 계정의 소셜 신원을 풀어 준다. 익명화 작업이 돌 때까지 기다리지
     * 않고 같은 소셜 계정으로 새로 가입하게 한다.
     */
    void releaseIdentity(UUID userId);

    /** 이 시각 전에 탈퇴했고 아직 익명화되지 않은 계정. 오래된 것부터 {@code limit}개. */
    List<UUID> findWithdrawnBefore(Instant cutoff, int limit);

    /** 이 시각 전에 탈퇴한 계정. 익명화 여부를 가리지 않는다. 오래된 것부터 {@code limit}개. */
    List<UUID> findAllWithdrawnBefore(Instant cutoff, int limit);
}
