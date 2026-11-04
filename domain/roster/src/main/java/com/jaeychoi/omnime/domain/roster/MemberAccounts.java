package com.jaeychoi.omnime.domain.roster;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 근무 멤버 번호와 회원 번호의 짝 — 근무표 하나 안에서만 뜻이 있다. 칸·신청·계산 결과는 근무 멤버 번호로 들고, 앱 응답·Omni 도구는 지금처럼
 * 사람을 회원 번호({@code userId})로 싣는다. 그 경계에서 이것으로 옮긴다 — 두 번호가 같다고 기대하지 않는다.
 *
 * @param accountOf 근무 멤버 번호 → 회원 번호
 */
public record MemberAccounts(Map<UUID, UUID> accountOf) {

    public static final MemberAccounts NONE = new MemberAccounts(Map.of());

    public MemberAccounts {
        accountOf = Map.copyOf(accountOf);
    }

    public static MemberAccounts of(Collection<RosterMember> members) {
        Map<UUID, UUID> accounts = new HashMap<>();
        members.forEach(member -> accounts.put(member.memberId(), member.accountId()));
        return new MemberAccounts(accounts);
    }

    /**
     * 응답에 싣는 사람 번호 — 회원 멤버면 회원 번호. 이 근무표에 줄이 없는 번호(게시 전에 뺀 멤버가 남긴 지난 계산 결과 등)는 근무 멤버 번호
     * 그대로 싣는다 — 이름을 찾지 못한 사람으로 보인다.
     */
    public UUID userIdOf(UUID memberId) {
        return accountOf.getOrDefault(memberId, memberId);
    }

    public List<UUID> userIdsOf(Collection<UUID> memberIds) {
        return memberIds.stream().map(this::userIdOf).toList();
    }

    /**
     * 앱이 회원 번호로 가리킨 칸 주인의 근무 멤버 번호(칸 바꾸기의 입력). 이 근무표의 멤버가 아니면 회원 번호를 그대로 돌려준다 — 근무 멤버
     * 번호는 그 회원 자신의 옛 회원 번호이거나 새로 만든 번호라 어느 근무 멤버와도 맞지 않고, 칸 검사가 옮기기 전과 같은 답("근무할 멤버가
     * 아니다"·"칸이 바뀌었다")으로 막는다.
     */
    public UUID memberIdOrUnmatched(UUID userId) {
        return memberIdOf(userId).orElse(userId);
    }

    /** 이 회원의 근무 멤버 번호. 이 근무표의 멤버가 아니면 비어 있다. */
    public Optional<UUID> memberIdOf(UUID userId) {
        return accountOf.entrySet().stream()
                .filter(entry -> entry.getValue().equals(userId))
                .map(Map.Entry::getKey)
                .findFirst();
    }
}
