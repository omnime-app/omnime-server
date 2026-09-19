package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * 요청과 후보가 얼마나 같은 데서 왔는지를 재는 등급표.
 *
 * <p>여기 있는 숫자를 그대로 적어 두는 이유는 <b>이 표가 곧 정책이기 때문이다.</b> 값이 움직이면
 * 대상 판정의 성격이 바뀌므로, 바뀌었다는 사실이 테스트에서 눈에 띄어야 한다.
 */
class OriginAffinityTest {

    private static final String SLACK = "slack";
    private static final String DISCORD = "discord";
    private static final String TEAM_ROOM = "C-TEAM";
    private static final String CLUB_ROOM = "C-CLUB";

    /** 앱 안 입력 요청의 출처는 모달리티 이름이고, 손으로 만든 일정의 출처는 비어 있다. */
    private static final InterpretationOrigin TYPED = InterpretationOrigin.of("text");

    private static final InterpretationOrigin PHOTO = InterpretationOrigin.of("image");
    private static final InterpretationOrigin MADE_BY_HAND = InterpretationOrigin.direct();
    private static final InterpretationOrigin SHARED = InterpretationOrigin.of(InterpretationSource.SHARE);
    private static final InterpretationOrigin SPOKEN = InterpretationOrigin.of(InterpretationSource.VOICE);

    @Test
    void scoresTheSameRoomHighest() {
        assertThat(affinity(SLACK, TEAM_ROOM, SLACK, TEAM_ROOM)).isEqualTo(1);
    }

    /**
     * 같은 슬랙이라는 것 말고는 공통점이 없다. <b>사실상 약한 반증이라</b> 방을 아는 쪽이 모르는
     * 쪽보다 낮게 나온다 — 이 순서가 뒤집히면 방을 알아낸 것이 손해가 된다.
     */
    @Test
    void scoresADifferentRoomBelowNotKnowingTheRoom() {
        double differentRoom = affinity(SLACK, TEAM_ROOM, SLACK, CLUB_ROOM);
        double roomUnknown = affinity(SLACK, TEAM_ROOM, SLACK, null);

        assertThat(differentRoom).isEqualTo(0.25);
        assertThat(roomUnknown).isEqualTo(0.85);
        assertThat(differentRoom).isLessThan(roomUnknown);
    }

    /**
     * 방 컬럼이 생기기 전에 쌓인 일정이 전부 이 자리로 온다. <b>같은 방과 거의 같아야 한다</b> —
     * 아무것도 알아내지 못한 것을 벌하면, 되메울 수 없는 그 행들에서 연동 신호가 영영 약해진다.
     */
    @Test
    void doesNotPunishSchedulesThatPredateTheRoomColumn() {
        assertThat(affinity(SLACK, TEAM_ROOM, SLACK, null)).isEqualTo(0.85);
        assertThat(affinity(SLACK, null, SLACK, TEAM_ROOM)).isEqualTo(0.85);
    }

    /** 빈 방 이름끼리 맞아떨어져 남남인 두 일정이 같은 방으로 묶이면 안 된다. */
    @Test
    void treatsABlankRoomAsUnknown() {
        assertThat(affinity(SLACK, "  ", SLACK, "  ")).isEqualTo(0.85);
    }

    @Test
    void findsNothingToAddBetweenDifferentProviders() {
        assertThat(affinity(SLACK, TEAM_ROOM, DISCORD, TEAM_ROOM)).isZero();
    }

    /**
     * <b>없음끼리 맞은 것은 알아낸 것이 없다는 뜻이다.</b> 손으로 만든 일정이 대다수라 이 자리에
     * 점수를 주면 거의 모든 후보가 함께 올라 절대 문턱만 내려간다 —
     * {@code asksBeforeCancellingWhatItWouldHaveChangedWithoutAsking}이 실제로 그것을 잡았다.
     */
    @Test
    void addsNothingWhenNeitherSideCarriesAMark() {
        assertThat(OriginAffinity.between(TYPED, MADE_BY_HAND)).isZero();
        assertThat(OriginAffinity.between(PHOTO, MADE_BY_HAND)).isZero();
        assertThat(OriginAffinity.between(PHOTO, TYPED)).isZero();
    }

    /**
     * 공유해 둔 일정을 나중에 복사해 앱에 붙여 넣는 일이 실제로 있다. <b>상관이 0은 아니지만 같은
     * 경로만큼은 아니다.</b> 방향이 어느 쪽이든 같은 값이다.
     */
    @Test
    void keepsAWeakLinkBetweenSharingAndTypingItIn() {
        assertThat(OriginAffinity.between(SHARED, MADE_BY_HAND)).isEqualTo(0.2);
        assertThat(OriginAffinity.between(TYPED, SHARED)).isEqualTo(0.2);
        assertThat(OriginAffinity.between(SHARED, PHOTO)).isEqualTo(0.2);
    }

    /** 둘 다 밖에서 왔다는 표시가 실제로 남아 있고 그것이 맞았다. 경로를 바꿔 말한 것보다 강하다. */
    @Test
    void scoresSharingOnBothSidesAboveACrossedPath() {
        assertThat(OriginAffinity.between(SHARED, SHARED)).isEqualTo(0.4);
        assertThat(OriginAffinity.between(SHARED, SHARED)).isGreaterThan(OriginAffinity.between(SHARED, MADE_BY_HAND));
    }

    /** 공유하기가 맞아도 연동 출처가 맞은 것을 넘지 못한다. 거친 신호가 정확한 신호를 이기지 않는다. */
    @Test
    void keepsTheSharePathBelowEveryConnectedMatch() {
        assertThat(OriginAffinity.between(SHARED, SHARED)).isLessThan(affinity(SLACK, TEAM_ROOM, SLACK, TEAM_ROOM));
        assertThat(OriginAffinity.between(SHARED, SHARED)).isLessThan(affinity(SLACK, TEAM_ROOM, SLACK, null));
    }

    /** 사용자가 앱에서 한 말은 무엇에 대해서든 나올 수 있어, 연동으로 만든 일정과는 잴 것이 없다. */
    @Test
    void findsNothingToAddAcrossTheTwoBands() {
        assertThat(OriginAffinity.between(TYPED, InterpretationOrigin.of(SLACK, TEAM_ROOM)))
                .isZero();
        assertThat(OriginAffinity.between(InterpretationOrigin.of(SLACK, TEAM_ROOM), SHARED))
                .isZero();
    }

    /**
     * <b>가장 흔한 짝이 0이어야 한다.</b> 손으로 만든 일정을 앱에서 친 말이 가리키는 것이 이 제품에서
     * 가장 흔한 조합이고, 그 자리가 0이라야 이 항을 더해도 통과선이 움직이지 않는다.
     */
    @Test
    void leavesTheMostCommonPairAtZero() {
        assertThat(OriginAffinity.between(TYPED, MADE_BY_HAND)).isZero();
        assertThat(affinity(SLACK, TEAM_ROOM, DISCORD, CLUB_ROOM)).isZero();
        assertThat(OriginAffinity.between(TYPED, InterpretationOrigin.of(SLACK, TEAM_ROOM)))
                .isZero();
    }

    /**
     * 음성은 자동화 설정에서만 따로 고를 수 있는 문이지, 밖에서 왔다는 표시가 아니다. <b>앱 안 입력과
     * 같은 자리에 선다</b> — 음성끼리에 점수를 주면 없음끼리 맞은 것에 점수를 주는 것과 같다.
     */
    @Test
    void treatsVoiceAsAnotherInAppInput() {
        assertThat(OriginAffinity.between(SPOKEN, SPOKEN)).isZero();
        assertThat(OriginAffinity.between(SPOKEN, MADE_BY_HAND)).isZero();
        assertThat(OriginAffinity.between(SPOKEN, TYPED)).isZero();
        assertThat(OriginAffinity.between(SPOKEN, SHARED)).isEqualTo(0.2);
        assertThat(OriginAffinity.between(SPOKEN, InterpretationOrigin.of(SLACK, TEAM_ROOM)))
                .as("음성도 사용자 무리다. 연동 무리로 새면 슬랙 일정과 잴 것이 생긴다")
                .isZero();
    }

    private static double affinity(
            String requestPlatform, String requestRoom, String candidatePlatform, String candidateRoom) {
        return OriginAffinity.between(
                InterpretationOrigin.of(requestPlatform, requestRoom),
                InterpretationOrigin.of(candidatePlatform, candidateRoom));
    }
}
