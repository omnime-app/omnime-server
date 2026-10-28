package com.jaeychoi.omnime.domain.moderation.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** 볼 수 있는 남의 것만 신고하고, 같은 대상을 24시간 안에 다시 신고하면 한 줄로 합친다. */
class SubmitReportTest {

    private static final Instant NOW = Instant.parse("2026-10-08T00:00:00Z");
    private static final UUID REPORTER = UUID.randomUUID();
    private static final UUID TEAM = UUID.randomUUID();
    private static final UUID OWNER = UUID.randomUUID();

    private final InMemoryReports reports = new InMemoryReports();
    private final ReportTargets visibleTeam = (reporter, type, targetId, token, code) -> targetId.equals(TEAM)
            ? Optional.of(new ReportedTarget(OWNER, TEAM, reporter.equals(OWNER)))
            : Optional.empty();

    @Test
    void recordsWhoIsResponsibleAndWhichTeamItBelongsTo() {
        SubmittedReport submitted = submitAt(NOW, REPORTER, TEAM, ReportReason.SPAM);

        assertThat(submitted.merged()).isFalse();
        assertThat(submitted.report().subjectUserId()).isEqualTo(OWNER);
        assertThat(submitted.report().teamId()).isEqualTo(TEAM);
        assertThat(submitted.report().status()).isEqualTo(ReportStatus.PENDING);
        assertThat(reports.all()).hasSize(1);
    }

    @Test
    void mergesARepeatWithinADayEvenWithAnotherReason() {
        Report first = submitAt(NOW, REPORTER, TEAM, ReportReason.SPAM).report();

        SubmittedReport again = submitAt(NOW.plus(Duration.ofHours(23)), REPORTER, TEAM, ReportReason.HARASSMENT);

        assertThat(again.merged()).isTrue();
        assertThat(again.report().id()).isEqualTo(first.id());
        assertThat(reports.all()).hasSize(1);
    }

    @Test
    void aReportAfterADayIsANewRow() {
        submitAt(NOW, REPORTER, TEAM, ReportReason.SPAM);

        SubmittedReport later = submitAt(NOW.plus(Duration.ofHours(25)), REPORTER, TEAM, ReportReason.SPAM);

        assertThat(later.merged()).isFalse();
        assertThat(reports.all()).hasSize(2);
    }

    @Test
    void theWindowIsTwentyFourHoursToTheMillisecond() {
        Report first = submitAt(NOW, REPORTER, TEAM, ReportReason.SPAM).report();

        SubmittedReport atTheEdge = submitAt(NOW.plus(Duration.ofHours(24)), REPORTER, TEAM, ReportReason.SPAM);
        SubmittedReport pastTheEdge =
                submitAt(NOW.plus(Duration.ofHours(24)).plusMillis(1), REPORTER, TEAM, ReportReason.SPAM);

        assertThat(atTheEdge.merged()).isTrue();
        assertThat(atTheEdge.report().id()).isEqualTo(first.id());
        assertThat(pastTheEdge.merged()).isFalse();
    }

    @Test
    void aRepeatAfterTheFirstWasResolvedIsANewRow() {
        Report first = submitAt(NOW, REPORTER, TEAM, ReportReason.SPAM).report();
        reports.resolve(first.id(), ReportStatus.DISMISSED);

        SubmittedReport again = submitAt(NOW.plus(Duration.ofHours(1)), REPORTER, TEAM, ReportReason.SPAM);

        assertThat(again.merged()).isFalse();
        assertThat(again.report().status()).isEqualTo(ReportStatus.PENDING);
        assertThat(reports.all()).hasSize(2);
    }

    @Test
    void refusesWhatTheReporterCannotSeeOrOwns() {
        assertThatThrownBy(() -> submitAt(NOW, REPORTER, UUID.randomUUID(), ReportReason.OTHER))
                .isInstanceOf(ReportTargetNotFoundException.class);
        assertThatThrownBy(() -> submitAt(NOW, OWNER, TEAM, ReportReason.OTHER))
                .isInstanceOf(OwnReportTargetException.class);
        assertThat(reports.all()).isEmpty();
    }

    /** 새 줄만 운영 쪽에 넘긴다. 24시간 안의 같은 신고로 합쳐진 것은 새 일이 아니다. */
    @Test
    void handsOnlyNewRowsToTheSupportIntake() {
        java.util.List<Report> handed = new java.util.ArrayList<>();
        SubmitReport withIntake = new SubmitReport(reports, visibleTeam, Clock.fixed(NOW, ZoneOffset.UTC), handed::add);

        withIntake.submit(REPORTER, ReportTargetType.TEAM, TEAM, ReportReason.SPAM, null, null);
        withIntake.submit(REPORTER, ReportTargetType.TEAM, TEAM, ReportReason.HARASSMENT, null, null);

        assertThat(handed).hasSize(1);
    }

    private SubmittedReport submitAt(Instant at, UUID reporter, UUID target, ReportReason reason) {
        return new SubmitReport(reports, visibleTeam, Clock.fixed(at, ZoneOffset.UTC))
                .submit(reporter, ReportTargetType.TEAM, target, reason, null, null);
    }
}
