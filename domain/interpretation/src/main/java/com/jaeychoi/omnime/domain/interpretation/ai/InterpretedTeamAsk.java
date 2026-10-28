package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.AskedTeamSettings;

/**
 * 모임 조각({@code create-team})이 읽은 것 — 누구를 어떻게 부르는가. 이름은 모델이 적은 그대로이고, 멤버에 맞추는 일은 서버가
 * 한다({@link com.jaeychoi.omnime.domain.interpretation.proposal.AskedTeamSettings}).
 *
 * @param with 부를 사람 이름. 비어 있으면 모든 멤버
 * @param apply 다른 멤버가 참여 신청을 할 수 있다. 말하지 않았으면 켬 — 앱의 새 모임 일정 기본값과 같다(2026-10-28 점검 E)
 * @param editable 참여자도 일정을 고칠 수 있다
 */
public record InterpretedTeamAsk(List<String> with, Boolean apply, Boolean editable) {

    public InterpretedTeamAsk {
        with = with == null
                ? List.of()
                : with.stream().filter(name -> name != null && !name.isBlank()).toList();
    }

    private static final Set<String> TEAM_TYPES = Set.of("PLAIN", "TODO", "CHALLENGE", "ANNIVERSARY", "ITINERARY");

    public static InterpretedTeamAsk none() {
        return new InterpretedTeamAsk(List.of(), null, null);
    }

    /**
     * 읽은 이름을 멤버에 맞춘 모임 설정(설계 3-3).
     *
     * <ol>
     *   <li>별명과 똑같으면(공백·대소문자·존칭 "씨"·"님" 무시) 그 사람.
     *   <li>똑같은 사람이 없고, 별명이 그 말을 품은 사람이 <b>딱 하나</b>면 그 사람("영희" → "김영희").
     *   <li>"서준이"처럼 끝의 "이"를 뗀 말로 다시 2를 본다.
     *   <li>둘 이상이거나 없으면 못 맞춘 이름.
     * </ol>
     *
     * <p>모두를 고른 것과 같으면(멤버 전원) 모든 멤버로 둔다 — 모델이 멤버 줄을 통째로 옮겨 적는 일이 있었다(실측). 기념일은 언제나 모든
     * 멤버다(모임 일정 만들기 규칙).
     *
     * @param kind 새 일정의 종류. 모임 일정 유형과 다섯 그대로 맞고, 모르는 값은 보통 일정
     */
    public AskedTeamSettings settingsFor(List<AskedTeamMembers.Member> members, String kind) {
        String type = kind != null && TEAM_TYPES.contains(kind) ? kind : "PLAIN";
        boolean applyOpen = !Boolean.FALSE.equals(apply);
        boolean participantsCanEdit = Boolean.TRUE.equals(editable);
        if (with.isEmpty() || "ANNIVERSARY".equals(type)) {
            return new AskedTeamSettings(type, true, List.of(), List.of(), applyOpen, participantsCanEdit);
        }
        Set<UUID> chosen = new LinkedHashSet<>();
        List<String> unmatched = new ArrayList<>();
        for (String name : with) {
            UUID found = match(name, members);
            if (found == null) {
                unmatched.add(name.strip());
            } else {
                chosen.add(found);
            }
        }
        boolean everyone = unmatched.isEmpty() && !members.isEmpty() && chosen.size() == members.size();
        return new AskedTeamSettings(
                type, everyone, everyone ? List.of() : List.copyOf(chosen), unmatched, applyOpen, participantsCanEdit);
    }

    private static UUID match(String name, List<AskedTeamMembers.Member> members) {
        String wanted = normalized(name);
        if (wanted.isEmpty()) {
            return null;
        }
        List<AskedTeamMembers.Member> same = members.stream()
                .filter(member -> normalized(member.nickname()).equals(wanted))
                .toList();
        if (!same.isEmpty()) {
            return same.size() == 1 ? same.getFirst().userId() : null;
        }
        UUID within = soleContaining(wanted, members);
        if (within == null && wanted.length() > 2 && wanted.endsWith("이")) {
            within = soleContaining(wanted.substring(0, wanted.length() - 1), members);
        }
        return within;
    }

    private static UUID soleContaining(String wanted, List<AskedTeamMembers.Member> members) {
        List<AskedTeamMembers.Member> hits = members.stream()
                .filter(member -> normalized(member.nickname()).contains(wanted))
                .toList();
        return hits.size() == 1 ? hits.getFirst().userId() : null;
    }

    private static String normalized(String name) {
        if (name == null) {
            return "";
        }
        String compact = name.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        return compact.length() > 1 && (compact.endsWith("씨") || compact.endsWith("님"))
                ? compact.substring(0, compact.length() - 1)
                : compact;
    }
}
