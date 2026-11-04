package com.jaeychoi.omnime.domain.roster.solve;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.AssignmentOrigin;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.check.MemberTally;
import com.jaeychoi.omnime.domain.roster.check.RosterCheck;
import com.jaeychoi.omnime.domain.roster.check.RosterRules;
import com.jaeychoi.omnime.domain.roster.check.RosterSheet;
import com.jaeychoi.omnime.domain.roster.request.MemberRequest;

/**
 * 대안의 숫자를 센다(화면 4절) — 풀이기의 점수가 아니라 <b>다듬기와 같은 규칙 검사({@link RosterRules})로 다시 센다</b>. 그래서 대안 카드의
 * "어긴 칸"과 고른 뒤 다듬기의 경고가 같은 수다. 탈퇴한 멤버로 남은 지난 칸은 필요 인원에 함께 든다.
 */
final class CandidateScoring {

    private CandidateScoring() {}

    /** 그 칸들로 다듬기를 채웠을 때의 규칙 검사. */
    static RosterCheck check(RosterSheet sheet, List<CandidateCell> cells) {
        return new RosterRules(sheet.withAssignments(assignments(sheet, cells))).check();
    }

    static CandidateScores scores(RosterSheet sheet, List<CandidateCell> cells) {
        RosterCheck check = check(sheet, cells);
        int met = 0;
        int total = 0;
        int most = Integer.MIN_VALUE;
        int least = Integer.MAX_VALUE;
        int weekendMost = Integer.MIN_VALUE;
        int weekendLeast = Integer.MAX_VALUE;
        for (MemberTally tally : check.tallies()) {
            met += tally.requestsMet();
            total += tally.requestsTotal();
            Integer desired = sheet.requests()
                    .of(tally.memberId())
                    .map(MemberRequest::desiredShiftCount)
                    .orElse(null);
            if (desired != null) {
                total++;
                met += tally.shifts() == desired ? 1 : 0;
            }
            most = Math.max(most, tally.shifts());
            least = Math.min(least, tally.shifts());
            weekendMost = Math.max(weekendMost, tally.weekendShifts());
            weekendLeast = Math.min(weekendLeast, tally.weekendShifts());
        }
        int percent = total == 0 ? 100 : (int) Math.round(100.0 * met / total);
        int spread = check.tallies().isEmpty() ? 0 : most - least;
        int weekendSpread = check.tallies().isEmpty() ? 0 : weekendMost - weekendLeast;
        return new CandidateScores(percent, spread, weekendSpread, maxConsecutive(cells), check.openWarnings());
    }

    /** 이 근무표의 칸만으로 센 가장 긴 연속 근무 일수. */
    static int maxConsecutive(List<CandidateCell> cells) {
        Map<UUID, Set<LocalDate>> days = cells.stream()
                .collect(Collectors.groupingBy(
                        CandidateCell::memberId,
                        Collectors.mapping(CandidateCell::date, Collectors.toCollection(TreeSet::new))));
        int longest = 0;
        for (Set<LocalDate> worked : days.values()) {
            int run = 0;
            LocalDate previous = null;
            for (LocalDate date : worked) {
                run = previous != null && previous.plusDays(1).equals(date) ? run + 1 : 1;
                longest = Math.max(longest, run);
                previous = date;
            }
        }
        return longest;
    }

    /** 대안의 칸 + 탈퇴한 멤버로 남은 지난 칸(다듬기에서 그대로 남는다). */
    static List<RosterAssignment> assignments(RosterSheet sheet, List<CandidateCell> cells) {
        Set<UUID> working = sheet.members().stream().map(RosterMember::memberId).collect(Collectors.toSet());
        List<RosterAssignment> all = new ArrayList<>();
        sheet.assignments().stream()
                .filter(cell -> !working.contains(cell.memberId()))
                .forEach(all::add);
        cells.forEach(cell -> all.add(cell.toAssignment(AssignmentOrigin.SOLVER)));
        return all;
    }
}
