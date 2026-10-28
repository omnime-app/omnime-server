package com.jaeychoi.omnime.domain.moderation.report;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 신고한다({@code POST /v1/reports}). 볼 수 있는 대상만, 내 것이 아닌 것만 신고한다. 같은 사람이 같은 대상을 24시간 안에 다시 신고하면 새
 * 줄을 만들지 않고 처음 줄을 돌려준다 — 신고함에서 한 사람이 같은 대상을 여러 번 눌러 수가 부풀지 않게. 운영자가 이미 처리한 줄에는 묶지
 * 않는다 — 처리한 뒤의 신고는 새 일이라 신고함에 다시 올라야 한다. 신고한 사실은 상대에게 알리지 않는다.
 */
@RequiredArgsConstructor
public class SubmitReport {

    static final Duration MERGE_WINDOW = Duration.ofHours(24);

    private final Reports reports;
    private final ReportTargets targets;
    private final Clock clock;
    private final ReportIntake intake;

    public SubmitReport(Reports reports, ReportTargets targets, Clock clock) {
        this(reports, targets, clock, ReportIntake.NONE);
    }

    /**
     * @throws ReportTargetNotFoundException 없거나 보이지 않는 대상이다(404)
     * @throws OwnReportTargetException 내 것이다(400)
     */
    public SubmittedReport submit(
            UUID reporterId,
            ReportTargetType type,
            UUID targetId,
            ReportReason reason,
            String inviteToken,
            String inviteCode) {
        ReportedTarget target = targets.find(reporterId, type, targetId, inviteToken, inviteCode)
                .orElseThrow(() -> new ReportTargetNotFoundException(type));
        if (target.ownedByReporter()) {
            throw new OwnReportTargetException(type);
        }
        Instant now = clock.instant();
        Optional<Report> earlier = reports.earliestSince(reporterId, type, targetId, now.minus(MERGE_WINDOW));
        if (earlier.isPresent()) {
            return new SubmittedReport(earlier.get(), true);
        }
        Report report = Report.submitted(reporterId, type, targetId, target, reason, now);
        reports.add(report);
        intake.received(report);
        return new SubmittedReport(report, false);
    }
}
