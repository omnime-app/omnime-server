package com.jaeychoi.omnime.domain.roster.solve;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.check.RosterPrecheck;
import com.jaeychoi.omnime.domain.roster.check.RosterRules;
import com.jaeychoi.omnime.domain.roster.check.RosterSheet;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.support.common.AfterCommit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 계산을 싣는 자리(설계 5절 "잡 흐름"). <b>근무표 행을 잠근 트랜잭션 안에서</b> 부른다 — 계산 줄(QUEUED)이 근무표를 바꾸는 쓰기와 같은 커밋에
 * 들어가는 아웃박스이고, 대기열에는 커밋된 뒤에만 id를 싣는다. 싣기가 실패해도 스윕이 다시 싣는다.
 *
 * <p><b>새 계산은 앞 계산을 덮는다</b> — 대안 다섯·빈 칸만 채우기는 대기·실행 중인 계산을 모두 취소한다. WHAT_IF는 아무것도 덮지 않는다(조건마다
 * 하나씩 함께 물어본다).
 */
@Slf4j
@RequiredArgsConstructor
public class QueueRosterSolve {

    private final RosterSolveRuns runs;
    private final RosterSolveQueue queue;
    private final RosterSolveEvents events;
    private final CheckRoster check;
    private final AfterCommit afterCommit;
    private final RosterSolveSettings settings;

    /** 저절로 싣는 계산의 선택 — 직접 고친 칸 남기기, 부족한 칸을 비워 두지 않고, 기본 시간. */
    public SolveOptions defaults() {
        return new SolveOptions(true, false, null, 0, settings.defaultTimeLimitSeconds());
    }

    public RosterSolveRun queue(
            RosterSnapshot snapshot,
            SolveKind kind,
            SolveOptions options,
            RunTrigger trigger,
            UUID requestedBy,
            Instant now) {
        UUID rosterId = snapshot.roster().id();
        if (kind != SolveKind.WHAT_IF) {
            runs.cancelActive(rosterId, now);
        }
        String draftHash = kind == SolveKind.FILL ? SolveProblems.fingerprint(workingCells(snapshot)) : null;
        RosterSolveRun run = RosterSolveRun.queued(rosterId, kind, options, trigger, requestedBy, draftHash, now);
        runs.insert(run);
        afterCommit.run(() -> {
            try {
                queue.enqueue(run.id());
            } catch (RuntimeException failure) {
                log.warn("roster solve run {} was not queued, the sweep will: {}", run.id(), failure.toString());
            }
        });
        return run;
    }

    /**
     * 대안 다섯을 저절로 다시 계산한다 — 신청을 닫았거나(정기 작업이나 모임장의 "지금 근무표 만들기", Q4) 대안 고르기에서 물어보기를 수락했다(화면
     * 4-1 ② "응답이 오면 다시 계산"). 신청 때문에 그날 칸을 채울 사람이 모자라면 계산하지 않고 부족을 적어 모임장에게 먼저 묻는다(화면 4-1
     * ②). 아니면 대안 다섯 계산을 싣는다 — 직접 고친 칸(수락한 칸)은 남긴다.
     */
    public RosterSolveRun autoSolve(RosterSnapshot snapshot, RunTrigger trigger, UUID by, Instant now) {
        RosterSheet sheet = check.sheetOf(snapshot);
        List<SlotShortage> shortages = shortagesOf(sheet);
        if (shortages.isEmpty()) {
            return queue(snapshot, SolveKind.FULL, defaults(), trigger, by, now);
        }
        runs.cancelActive(snapshot.roster().id(), now);
        RosterSolveRun run = RosterSolveRun.shortage(snapshot.roster().id(), defaults(), trigger, by, shortages, now);
        runs.insert(run);
        events.finished(snapshot.roster(), run, 0);
        return run;
    }

    /** 사전 점검 ②의 부족 칸에 그날 "안 돼요"를 낸 사람(그 포지션을 할 수 있는)을 붙인다 — 다시 묻기의 대상. */
    static List<SlotShortage> shortagesOf(RosterSheet sheet) {
        RosterPrecheck precheck = new RosterRules(sheet).precheck();
        List<SlotShortage> found = new ArrayList<>();
        for (RosterPrecheck.DayShortage day : precheck.days()) {
            List<UUID> unavailable = sheet.members().stream()
                    .filter(member -> member.canDo(day.positionId()))
                    .map(RosterMember::userId)
                    .filter(userId -> sheet.requests().has(userId, day.date(), RequestKind.UNAVAILABLE))
                    .toList();
            found.add(new SlotShortage(
                    day.date(), day.shiftId(), day.positionId(), day.needed(), day.available(), unavailable));
        }
        return found;
    }

    /** 다듬기 revision에서 지금 근무할 멤버의 칸. */
    static List<RosterAssignment> workingCells(RosterSnapshot snapshot) {
        Set<UUID> working = snapshot.members().stream()
                .filter(member -> !member.left())
                .map(RosterMember::userId)
                .collect(Collectors.toSet());
        return snapshot.assignments().stream()
                .filter(cell -> working.contains(cell.userId()))
                .toList();
    }
}
