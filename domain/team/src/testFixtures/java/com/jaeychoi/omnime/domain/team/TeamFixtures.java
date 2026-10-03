package com.jaeychoi.omnime.domain.team;

import java.nio.charset.StandardCharsets;

import com.jaeychoi.omnime.domain.team.invite.InviteCodeDigest;

/** 시험이 신경 쓰지 않는 칸의 기본값. */
public final class TeamFixtures {

    private TeamFixtures() {}

    /** 시험용 코드 비밀키(32바이트). */
    public static final InviteCodeDigest DIGEST =
            new InviteCodeDigest("omnime-test-team-invite-code-key!".getBytes(StandardCharsets.US_ASCII));

    /** 끝나는 날 없는 모임. */
    public static TeamDraft draft(String name, JoinPolicy joinPolicy) {
        return new TeamDraft(name, null, null, "#FF8A00", null, joinPolicy, null, null);
    }

    public static TeamDraft draft(JoinPolicy joinPolicy) {
        return draft("주말 등산", joinPolicy);
    }
}
