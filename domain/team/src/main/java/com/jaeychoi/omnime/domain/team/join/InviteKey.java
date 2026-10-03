package com.jaeychoi.omnime.domain.team.join;

/** 초대를 여는 열쇠 — 링크·QR의 토큰이나 손으로 적은 코드. */
public sealed interface InviteKey {

    static InviteKey token(String token) {
        return new Token(token);
    }

    static InviteKey code(String code) {
        return new Code(code);
    }

    record Token(String value) implements InviteKey {

        @Override
        public String toString() {
            return "Token(…)";
        }
    }

    record Code(String value) implements InviteKey {

        @Override
        public String toString() {
            return "Code(…)";
        }
    }
}
