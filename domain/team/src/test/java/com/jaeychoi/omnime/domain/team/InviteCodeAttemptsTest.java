package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.invite.TeamInviteCodeAttemptsException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteNotFoundException;
import com.jaeychoi.omnime.domain.team.join.InviteKey;
import com.jaeychoi.omnime.domain.team.join.JoinOutcome;

/** 손으로 적은 코드는 틀린 시도만 센다. 토큰은 세지 않는다. */
class InviteCodeAttemptsTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();
    private final UUID me = UUID.randomUUID();

    @Test
    void countsOnlyWrongCodesAndBlocksTheTenthOnwardEvenForTheRightCode() {
        var created = world.team(owner, JoinPolicy.AUTO);

        world.resolve.resolve(me, InviteKey.code(created.invite().code()));
        assertThat(world.codeAttempts.failuresOf(me)).isZero();
        for (int i = 0; i < 10; i++) {
            assertThatThrownBy(() -> world.resolve.resolve(me, InviteKey.code("ZZZZZZ")))
                    .isInstanceOf(TeamInviteNotFoundException.class);
        }

        assertThat(world.codeAttempts.failuresOf(me)).isEqualTo(10);
        assertThatThrownBy(() ->
                        world.join.join(me, InviteKey.code(created.invite().code())))
                .isInstanceOf(TeamInviteCodeAttemptsException.class);
        assertThat(world.codeAttempts.failuresOf(me)).as("막힌 시도는 다시 세지 않는다").isEqualTo(10);
    }

    @Test
    void neverLimitsTheLinkTokenAndCountsAMalformedCodeAsWrong() {
        var created = world.team(owner, JoinPolicy.AUTO);

        assertThatThrownBy(() -> world.resolve.resolve(me, InviteKey.code("not-a-code")))
                .isInstanceOf(TeamInviteNotFoundException.class);
        assertThatThrownBy(() -> world.resolve.resolve(me, InviteKey.token("unknown-token")))
                .isInstanceOf(TeamInviteNotFoundException.class);

        assertThat(world.codeAttempts.failuresOf(me)).isEqualTo(1);
        for (int i = 0; i < 9; i++) {
            assertThatThrownBy(() -> world.resolve.resolve(me, InviteKey.code("ZZZZZZ")))
                    .isInstanceOf(TeamInviteNotFoundException.class);
        }
        assertThat(world.join
                        .join(me, InviteKey.token(created.invite().token()))
                        .outcome())
                .isEqualTo(JoinOutcome.JOINED);
    }
}
