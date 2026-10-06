package com.jaeychoi.omnime.domain.team.invite;

import java.util.function.Predicate;

/**
 * 새로 뽑은 초대 토큰·코드와 그것을 찾는 열쇠. 저장소는 열쇠({@link #tokenHash()}·{@link #codeDigest()})로 찾고, 원문은 잠가서
 * 모임장에게 다시 보여 줄 때만 푼다.
 */
public record InviteSecrets(InviteToken token, byte[] tokenHash, InviteCode code, byte[] codeDigest) {

    /** 코드가 겹칠 때 다시 뽑는 횟수. 10억 가지 중 겹칠 일은 드물어 이만큼이면 넉넉하다. */
    static final int CODE_ATTEMPTS = 5;

    /**
     * 토큰과 코드를 새로 뽑는다. 코드가 이미 쓰이고 있으면 다시 뽑는다.
     *
     * @param codeTaken 이 열쇠의 코드가 이미 어느 모임에 쓰이고 있나
     */
    public static InviteSecrets issue(InviteCodeDigest digest, Predicate<byte[]> codeTaken) {
        InviteToken token = InviteToken.generate();
        for (int attempt = 0; attempt < CODE_ATTEMPTS; attempt++) {
            InviteCode code = InviteCode.generate();
            byte[] codeDigest = digest.of(code);
            if (!codeTaken.test(codeDigest)) {
                return new InviteSecrets(token, token.hash(), code, codeDigest);
            }
        }
        throw new IllegalStateException("could not find a free invite code in " + CODE_ATTEMPTS + " attempts");
    }

    @Override
    public String toString() {
        return "InviteSecrets(…)";
    }
}
