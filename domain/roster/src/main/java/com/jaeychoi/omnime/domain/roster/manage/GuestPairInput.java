package com.jaeychoi.omnime.domain.roster.manage;

import java.time.LocalDate;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.rules.PairKind;

/**
 * 임시 멤버가 든 근무 짝 하나의 입력(임시 멤버 서버 2, 화면 5-6). 두 사람 중 하나 이상이 임시 멤버여야 한다 — 회원끼리 짝은 근무 규칙에서
 * 정한다.
 *
 * @param hard 비면 반드시
 */
public record GuestPairInput(PairKind kind, Person first, Person second, LocalDate from, LocalDate to, Boolean hard) {

    /**
     * 짝의 한 사람 — 셋 중 정확히 하나. 근무표를 만들 때는 아직 근무 멤버 번호가 없어 임시 멤버를 이름으로 가리킨다.
     *
     * @param userId 회원 멤버의 회원 번호
     * @param memberId 이 근무표의 근무 멤버 번호(만든 뒤에만)
     * @param guestName 같은 요청으로 만드는 임시 멤버의 이름(만들 때만)
     */
    public record Person(UUID userId, UUID memberId, String guestName) {

        public static Person account(UUID userId) {
            return new Person(userId, null, null);
        }

        public static Person member(UUID memberId) {
            return new Person(null, memberId, null);
        }

        public static Person guest(String name) {
            return new Person(null, null, name);
        }
    }
}
