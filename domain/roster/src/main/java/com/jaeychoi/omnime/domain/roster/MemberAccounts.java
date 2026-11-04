package com.jaeychoi.omnime.domain.roster;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 근무 멤버 번호와 회원 번호의 짝 — 근무표 하나 안에서만 뜻이 있다. 칸·신청·계산 결과는 근무 멤버 번호로 들고, 앱 응답·Omni 도구는 지금처럼
 * 사람을 {@code userId}로 싣는다. 그 경계에서 이것으로 옮긴다 — 두 번호가 같다고 기대하지 않는다.
 *
 * <p>임시 멤버(임시 멤버 서버 2)는 회원 번호가 없다 — {@code accountOf}에 들지 않고 이름만 {@code guestNames}에 든다. 응답의 {@code userId}는
 * 근무 멤버 번호 그대로다({@link #userIdOf}, 설계 S2).
 *
 * @param accountOf 근무 멤버 번호 → 회원 번호(회원 멤버만)
 * @param guestNames 근무 멤버 번호 → 임시 멤버 이름
 */
public record MemberAccounts(Map<UUID, UUID> accountOf, Map<UUID, String> guestNames) {

    public static final MemberAccounts NONE = new MemberAccounts(Map.of(), Map.of());

    public MemberAccounts {
        accountOf = Map.copyOf(accountOf);
        guestNames = Map.copyOf(guestNames);
    }

    /** 회원 멤버만. */
    public MemberAccounts(Map<UUID, UUID> accountOf) {
        this(accountOf, Map.of());
    }

    public static MemberAccounts of(Collection<RosterMember> members) {
        Map<UUID, UUID> accounts = new HashMap<>();
        Map<UUID, String> guests = new HashMap<>();
        members.forEach(member -> {
            if (member.guest()) {
                guests.put(member.memberId(), member.guestName());
            } else {
                accounts.put(member.memberId(), member.accountId());
            }
        });
        return new MemberAccounts(accounts, guests);
    }

    /**
     * 응답에 싣는 사람 번호 — 회원 멤버면 회원 번호, 임시 멤버면 근무 멤버 번호. 이 근무표에 줄이 없는 번호(게시 전에 뺀 멤버가 남긴 지난 계산
     * 결과 등)도 근무 멤버 번호 그대로 싣는다 — 이름을 찾지 못한 사람으로 보인다.
     */
    public UUID userIdOf(UUID memberId) {
        return accountOf.getOrDefault(memberId, memberId);
    }

    public List<UUID> userIdsOf(Collection<UUID> memberIds) {
        return memberIds.stream().map(this::userIdOf).toList();
    }

    /** 응답의 사람 번호({@link #userIdOf})가 임시 멤버인가 — 임시 멤버의 응답 번호는 근무 멤버 번호다. */
    public boolean isGuest(UUID userId) {
        return guestNames.containsKey(userId);
    }

    /** 임시 멤버의 이름. 임시 멤버가 아니면 비어 있다. @param userId 응답의 사람 번호(임시 멤버면 근무 멤버 번호) */
    public Optional<String> guestName(UUID userId) {
        return Optional.ofNullable(guestNames.get(userId));
    }

    /** 회원 이름({@code userId} → 이름)에 임시 멤버 이름을 얹는다 — 응답·Omni가 사람 이름을 한 표로 찾는다. */
    public Map<UUID, String> withGuestNames(Map<UUID, String> accountNames) {
        Map<UUID, String> names = new HashMap<>(accountNames);
        names.putAll(guestNames);
        return names;
    }

    /** 다른 근무표의 짝과 합친다(모임 카드처럼 근무표 여럿의 사람을 한 번에 물을 때). */
    public MemberAccounts and(MemberAccounts other) {
        Map<UUID, UUID> accounts = new HashMap<>(accountOf);
        accounts.putAll(other.accountOf);
        Map<UUID, String> guests = new HashMap<>(guestNames);
        guests.putAll(other.guestNames);
        return new MemberAccounts(accounts, guests);
    }

    /**
     * 앱이 {@code userId}로 가리킨 칸 주인의 근무 멤버 번호(칸 바꾸기의 입력). 회원이면 그 회원의 근무 멤버 번호, 임시 멤버면 받은 번호가 곧 근무
     * 멤버 번호다. 이 근무표의 멤버가 아니면 받은 번호를 그대로 돌려준다 — 어느 근무 멤버와도 맞지 않고, 칸 검사가 옮기기 전과 같은 답("근무할
     * 멤버가 아니다"·"칸이 바뀌었다")으로 막는다.
     */
    public UUID memberIdOrUnmatched(UUID userId) {
        return memberIdOf(userId).orElse(userId);
    }

    /** 이 회원의 근무 멤버 번호. 이 근무표의 회원 멤버가 아니면 비어 있다(임시 멤버는 회원이 아니다). */
    public Optional<UUID> memberIdOf(UUID userId) {
        return accountOf.entrySet().stream()
                .filter(entry -> entry.getValue().equals(userId))
                .map(Map.Entry::getKey)
                .findFirst();
    }
}
