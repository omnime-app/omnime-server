package com.jaeychoi.omnime.domain.roster.solve;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.PublishedNeighbours;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.request.MemberRequest;
import com.jaeychoi.omnime.domain.roster.request.SubmittedRequests;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;

/**
 * 풀이기에 넘기는 문제 하나 — 근무표 하나를 계산할 때 보는 것 전부. 저장소를 모른다. 풀이기 어댑터는 이것만 보고 모델을 만든다.
 *
 * <p><b>조건의 뜻은 {@code RosterRules}와 같다</b>(설계 1절 "조건 하나 = 검사 함수 하나 + 풀이기 제약 하나"). 그래서 오픈·마감 근무처럼
 * 규칙이 정하는 것은 여기서 {@code RosterRules}가 쓰는 값 그대로 넘긴다.
 *
 * @param members 지금 근무할 멤버(떠나지 않은), 넣은 차례
 * @param demand 날·근무·포지션마다 채울 인원(0인 칸은 없다)
 * @param start 푸는 첫날 — 게시된 근무표면 근무표 시간대의 오늘(그 앞의 지난날은 {@code neighbours}에 고정된 근무로 든다)
 * @param neighbours 근무표 경계 — 게시된 다른 근무표의 근무와 이 근무표의 지난날 칸
 * @param fixed 바꾸지 않는 칸 — 빈 칸만 채우기의 정한 칸, 다시 짜기의 직접 고친 칸
 * @param openingShiftIds 오픈(가장 일찍 시작하는 야간 아닌 근무) — 마감 다음 날 오픈 금지가 본다. 의미가 없으면 비어 있다
 * @param closingShiftIds 마감(가장 늦게 끝나는 야간 아닌 근무)
 */
public record SolveProblem(
        LocalDate start,
        LocalDate end,
        RuleBook rules,
        List<RosterMember> members,
        List<SlotDemand> demand,
        Set<LocalDate> holidays,
        PublishedNeighbours neighbours,
        SubmittedRequests requests,
        List<CandidateCell> fixed,
        Set<String> openingShiftIds,
        Set<String> closingShiftIds) {

    public SolveProblem {
        members = List.copyOf(members);
        demand = List.copyOf(demand);
        holidays = Set.copyOf(holidays);
        neighbours = neighbours == null ? PublishedNeighbours.NONE : neighbours;
        requests = requests == null ? SubmittedRequests.NONE : requests;
        fixed = List.copyOf(fixed);
        openingShiftIds = Set.copyOf(openingShiftIds);
        closingShiftIds = Set.copyOf(closingShiftIds);
    }

    public List<LocalDate> dates() {
        return start.datesUntil(end.plusDays(1)).toList();
    }

    /**
     * 같은 입력인지 가르는 지문(설계 5절 "입력 해시가 같으면 다시 풀지 않는다"). 순서가 없는 것은 정렬해 적는다 — 같은 입력이면 늘 같은
     * 글이 된다.
     */
    public String fingerprint() {
        StringBuilder text = new StringBuilder();
        text.append(start).append('~').append(end).append('\n');
        text.append(rules).append('\n');
        members.forEach(member -> text.append(member.memberId())
                .append(member.positionIds())
                .append(member.weeklyMaxDays())
                .append('\n'));
        demand.stream()
                .sorted(Comparator.comparing(SlotDemand::date)
                        .thenComparing(SlotDemand::shiftId)
                        .thenComparing(slot -> String.valueOf(slot.positionId())))
                .forEach(slot -> text.append(slot).append('\n'));
        holidays.stream().sorted().forEach(date -> text.append(date).append(','));
        text.append('\n');
        neighbours.shifts().stream()
                .sorted(Comparator.comparing((PublishedNeighbours.Shift shift) -> shift.date())
                        .thenComparing(shift -> shift.memberId())
                        .thenComparing(shift -> shift.shift().id())
                        .thenComparing(shift -> String.valueOf(shift.rosterId())))
                .forEach(shift -> text.append(shift.memberId())
                        .append(shift.date())
                        .append(shift.shift())
                        .append('\n'));
        neighbours.covered().entrySet().stream()
                .sorted(java.util.Map.Entry.comparingByKey())
                .forEach(entry -> text.append(entry.getKey())
                        .append(entry.getValue().stream().sorted().toList())
                        .append('\n'));
        requests.byMember().values().stream()
                .sorted(Comparator.comparing(MemberRequest::memberId))
                .forEach(request -> text.append(request.memberId())
                        .append(request.days())
                        .append(request.desiredShiftCount())
                        .append('\n'));
        fixed.stream().sorted(CandidateCell.ORDER).forEach(cell -> text.append(cell)
                .append('\n'));
        text.append(openingShiftIds.stream().sorted().collect(Collectors.joining(",")));
        text.append('/');
        text.append(closingShiftIds.stream().sorted().collect(Collectors.joining(",")));
        return sha256(text.toString());
    }

    public List<UUID> memberIds() {
        return members.stream().map(RosterMember::memberId).toList();
    }

    static String sha256(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
