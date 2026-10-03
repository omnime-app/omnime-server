package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.invite.TeamInviteCodeAttemptsException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteNotFoundException;
import com.jaeychoi.omnime.domain.team.join.InviteKey;
import com.jaeychoi.omnime.domain.team.join.JoinOutcome;
import com.jaeychoi.omnime.domain.team.join.TeamFullException;
import com.jaeychoi.omnime.domain.team.manage.CreatedTeam;

/**
 * 틀린 코드 시도(사용자마다 10분에 10번)의 경계값. "10번"은 <b>틀린 시도 10번까지는 404로 답하고 11번째 시도부터 429</b>라는 뜻으로
 * 고정한다 — 10번째 틀린 시도가 하기도 전에 막히면 광고보다 하나 적게 준 것이다.
 *
 * <p>세는 것은 코드로 찾다가 못 찾은 것뿐이다. 맞는 코드로 미리보기 → 들어가기를 오가는 것, 링크·QR의 토큰, 코드는 맞았지만 모임이
 * 꽉 찬 것은 세지 않는다. 창이 끝나 다시 0부터인 것은 Redis 쪽 시험이 본다(여기 대역에는 창이 없다).
 */
class InviteCodeAttemptsBoundaryTest {

    private static final String WRONG = "ZZZZZZ";

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();
    private final UUID me = UUID.randomUUID();

    @Test
    void answersTheTenthWrongCodeWithNotFoundAndOnlyTheEleventhAttemptWithTooMany() {
        for (int i = 1; i <= 9; i++) {
            assertThatThrownBy(() -> world.resolve.resolve(me, InviteKey.code(WRONG)))
                    .isInstanceOf(TeamInviteNotFoundException.class);
        }

        assertThatThrownBy(() -> world.resolve.resolve(me, InviteKey.code(WRONG)))
                .as("10번째 틀린 시도는 아직 막지 않고 404로 답한다")
                .isInstanceOf(TeamInviteNotFoundException.class);
        assertThat(world.codeAttempts.failuresOf(me)).isEqualTo(10);
        assertThatThrownBy(() -> world.resolve.resolve(me, InviteKey.code(WRONG)))
                .as("11번째 시도가 429다")
                .isInstanceOf(TeamInviteCodeAttemptsException.class);
        assertThat(world.codeAttempts.failuresOf(me)).as("막힌 시도는 세지 않는다").isEqualTo(10);
    }

    /** 9번 틀린 뒤의 맞는 코드는 들어가고, 세지도 않는다. */
    @Test
    void letsTheRightCodeInAfterNineWrongOnesWithoutCountingIt() {
        CreatedTeam team = world.team(owner, JoinPolicy.AUTO);
        failTimes(9);

        assertThat(world.join.join(me, InviteKey.code(team.invite().code())).outcome())
                .isEqualTo(JoinOutcome.JOINED);
        assertThat(world.codeAttempts.failuresOf(me)).isEqualTo(9);
    }

    /** 10번 틀린 뒤에는 맞는 코드도 막는다 — 맞혀 보기의 마지막 한 번을 주지 않는다. 토큰은 여전히 된다. */
    @Test
    void blocksEvenTheRightCodeAfterTenWrongOnesButNeverTheToken() {
        CreatedTeam team = world.team(owner, JoinPolicy.AUTO);
        failTimes(10);

        assertThatThrownBy(
                        () -> world.join.join(me, InviteKey.code(team.invite().code())))
                .isInstanceOf(TeamInviteCodeAttemptsException.class);
        assertThat(world.join.join(me, InviteKey.token(team.invite().token())).outcome())
                .isEqualTo(JoinOutcome.JOINED);
    }

    /** 맞는 코드로 미리보기를 스무 번 해도 하나도 세지 않는다. */
    @Test
    void neverCountsSuccessfulCodeLookups() {
        CreatedTeam team = world.team(owner, JoinPolicy.AUTO);

        for (int i = 0; i < 20; i++) {
            world.resolve.resolve(me, InviteKey.code(team.invite().code()));
        }

        assertThat(world.codeAttempts.failuresOf(me)).isZero();
    }

    /** 틀린 토큰은 몇 번이든 404이고 코드 시도에 들지 않는다 — 43자 토큰은 맞혀 볼 수 없다. */
    @Test
    void neverCountsTokenLookupsEvenWrongOnes() {
        for (int i = 0; i < 20; i++) {
            String wrongToken = "not-a-real-token-" + i;
            assertThatThrownBy(() -> world.resolve.resolve(me, InviteKey.token(wrongToken)))
                    .isInstanceOf(TeamInviteNotFoundException.class);
        }

        assertThat(world.codeAttempts.failuresOf(me)).isZero();
    }

    /** 코드는 맞았지만 모임이 꽉 차 못 들어간 것은 틀린 시도가 아니다. */
    @Test
    void doesNotCountARightCodeThatHitAFullTeam() {
        world.limits.put(owner, new TeamAllowance(5, 1));
        CreatedTeam team = world.team(owner, JoinPolicy.AUTO);

        assertThatThrownBy(
                        () -> world.join.join(me, InviteKey.code(team.invite().code())))
                .isInstanceOf(TeamFullException.class);
        assertThat(world.codeAttempts.failuresOf(me)).isZero();
    }

    /** 소문자와 앞뒤 공백은 같은 코드로 읽고 세지 않는다(고정). */
    @Test
    void readsALowercaseCodeWithSurroundingSpacesAsTheSameCode() {
        CreatedTeam team = world.team(owner, JoinPolicy.AUTO);

        assertThat(world.join
                        .join(me, InviteKey.code("  " + team.invite().code().toLowerCase(Locale.ROOT) + "\t"))
                        .outcome())
                .isEqualTo(JoinOutcome.JOINED);
        assertThat(world.codeAttempts.failuresOf(me)).isZero();
    }

    /** 코드 모양이 아닌 것(5자·7자·가운데 공백·헷갈리는 0)도 틀린 시도 하나다(고정) — 없는 코드와 같다. */
    @Test
    void countsMalformedCodesAsWrongAttempts() {
        String code = world.team(owner, JoinPolicy.AUTO).invite().code();
        String[] malformed = {code.substring(0, 5), code + "A", code.substring(0, 3) + " " + code.substring(3), "0OOOOO"
        };

        for (String typed : malformed) {
            assertThatThrownBy(() -> world.resolve.resolve(me, InviteKey.code(typed)))
                    .isInstanceOf(TeamInviteNotFoundException.class);
        }

        assertThat(world.codeAttempts.failuresOf(me)).isEqualTo(malformed.length);
    }

    private void failTimes(int times) {
        for (int i = 0; i < times; i++) {
            assertThatThrownBy(() -> world.resolve.resolve(me, InviteKey.code(WRONG)))
                    .isInstanceOf(TeamInviteNotFoundException.class);
        }
    }
}
