package com.jaeychoi.omnime.domain.admin.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.InMemoryAdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;
import com.jaeychoi.omnime.domain.admin.suspension.AdminUserSuspension;
import com.jaeychoi.omnime.domain.admin.suspension.AdminUserSuspensions;
import com.jaeychoi.omnime.domain.admin.suspension.SuspendUser;
import com.jaeychoi.omnime.domain.admin.team.AdminTeamDetail;
import com.jaeychoi.omnime.domain.admin.team.AdminTeamOriginal;
import com.jaeychoi.omnime.domain.admin.team.AdminTeamRepository;
import com.jaeychoi.omnime.domain.admin.team.AdminTeamSummary;
import com.jaeychoi.omnime.domain.admin.team.HiddenTeam;
import com.jaeychoi.omnime.domain.admin.team.ModerateTeam;
import com.jaeychoi.omnime.domain.admin.team.TeamModerationEffects;
import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

/** 처리는 같은 대상의 처리 대기 신고를 모두 닫고, 신고한 사람에게 한 번 알린다. 다시 처리하지 않는다. */
class ResolveReportTest {

    private static final Instant NOW = Instant.parse("2026-10-08T00:00:00Z");
    private static final UUID ADMIN = UUID.randomUUID();
    private static final UUID SUBJECT = UUID.randomUUID();
    private static final UUID TEAM = UUID.randomUUID();
    private static final UUID FIRST = UUID.randomUUID();
    private static final UUID SECOND = UUID.randomUUID();
    private static final UUID USER_REPORT = UUID.randomUUID();
    private static final UUID REPORTER_A = UUID.randomUUID();
    private static final UUID REPORTER_B = UUID.randomUUID();

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final InMemoryAdminAuditLogRepository logs = new InMemoryAdminAuditLogRepository();
    private final RecordAdminAction audit = new RecordAdminAction(logs, clock);
    private final Map<UUID, String> status =
            new HashMap<>(Map.of(FIRST, "PENDING", SECOND, "PENDING", USER_REPORT, "PENDING"));
    private final List<List<ClosedReport>> notified = new ArrayList<>();
    private final List<String> actions = new ArrayList<>();

    private final AdminReportRepository reports = new AdminReportRepository() {
        @Override
        public AdminReportPage list(String filter, Instant now, PageRequest page) {
            return new AdminReportPage(List.of(), 0, 20, 0, 0, 0);
        }

        @Override
        public Optional<AdminReportDetail> detail(UUID reportId) {
            return Optional.empty();
        }

        @Override
        public Optional<AdminReportOriginal> original(UUID reportId) {
            return Optional.empty();
        }

        @Override
        public Optional<ReportRef> find(UUID reportId) {
            if (reportId.equals(USER_REPORT)) {
                return Optional.of(new ReportRef(
                        USER_REPORT, status.get(USER_REPORT), "USER", SUBJECT, SUBJECT, null, "HARASSMENT"));
            }
            return Optional.ofNullable(status.get(reportId))
                    .map(current -> new ReportRef(reportId, current, "TEAM", TEAM, SUBJECT, TEAM, "SPAM"));
        }

        @Override
        public List<ClosedReport> closePending(
                String targetType, UUID targetId, ReportResolution resolution, UUID adminId, Instant at) {
            List<ClosedReport> closed = new ArrayList<>();
            if (targetType.equals("TEAM")) {
                for (UUID id : List.of(FIRST, SECOND)) {
                    if (status.get(id).equals("PENDING")) {
                        status.put(id, resolution.closedStatus());
                        closed.add(new ClosedReport(id, id.equals(FIRST) ? REPORTER_A : REPORTER_B, resolution));
                    }
                }
            } else if (status.get(USER_REPORT).equals("PENDING")) {
                status.put(USER_REPORT, resolution.closedStatus());
                closed.add(new ClosedReport(USER_REPORT, REPORTER_A, resolution));
            }
            return closed;
        }
    };

    private final SuspendUser suspendUser = new SuspendUser(
            new AdminUserSuspensions() {
                @Override
                public boolean suspend(UUID userId, Instant at, Instant until, String reason) {
                    actions.add("suspend " + userId + " " + reason);
                    return true;
                }

                @Override
                public boolean lift(UUID userId) {
                    return false;
                }

                @Override
                public Optional<AdminUserSuspension> of(UUID userId) {
                    return Optional.of(new AdminUserSuspension(NOW, null, "x", true));
                }
            },
            audit,
            clock);

    private final ModerateTeam moderateTeam = new ModerateTeam(
            new AdminTeamRepository() {
                @Override
                public PageResult<AdminTeamSummary> find(
                        UUID teamId, UUID ownerId, boolean hiddenOnly, Instant now, PageRequest page) {
                    return new PageResult<>(List.of(), 0, 20, 0);
                }

                @Override
                public Optional<AdminTeamDetail> detail(UUID teamId, Instant now) {
                    return Optional.empty();
                }

                @Override
                public Optional<AdminTeamOriginal> original(UUID teamId) {
                    return Optional.empty();
                }

                @Override
                public Optional<HiddenTeam> hide(UUID teamId, Instant at) {
                    actions.add("hide " + teamId);
                    return Optional.of(new HiddenTeam(teamId, SUBJECT, "모임", false, at));
                }

                @Override
                public Optional<HiddenTeam> unhide(UUID teamId, Instant at) {
                    return Optional.empty();
                }

                @Override
                public boolean exists(UUID teamId) {
                    return true;
                }
            },
            new TeamModerationEffects() {
                @Override
                public void hidden(HiddenTeam team) {}

                @Override
                public void unhidden(HiddenTeam team) {}
            },
            audit,
            clock);

    private final ResolveReport resolve =
            new ResolveReport(reports, suspendUser, moderateTeam, notified::add, audit, clock);

    @Test
    void hidingTheTeamClosesEveryPendingReportOnItAndNotifiesEachReporter() {
        int closed = resolve.resolve(ADMIN, FIRST, ReportResolution.HIDE_TEAM, null, null, "ip");

        assertThat(closed).isEqualTo(2);
        assertThat(actions).containsExactly("hide " + TEAM);
        assertThat(status).containsEntry(FIRST, "ACTIONED").containsEntry(SECOND, "ACTIONED");
        assertThat(notified).singleElement().satisfies(batch -> assertThat(batch)
                .extracting(ClosedReport::reporterId)
                .containsExactly(REPORTER_A, REPORTER_B));
        assertThat(logs.appended())
                .extracting(log -> log.action())
                .containsExactly(AdminAuditAction.HIDE_TEAM, AdminAuditAction.RESOLVE_REPORT);
        assertThat(logs.appended().get(1).detail()).isEqualTo("action=HIDE_TEAM closed=2");
    }

    @Test
    void suspendingGoesToTheResponsibleUserWithTheReportReasonByDefault() {
        resolve.resolve(ADMIN, USER_REPORT, ReportResolution.SUSPEND_USER, null, null, "ip");

        assertThat(actions).containsExactly("suspend " + SUBJECT + " 신고 처리: HARASSMENT");
        assertThat(status).containsEntry(USER_REPORT, "ACTIONED");
    }

    @Test
    void dismissingClosesWithoutAction() {
        resolve.resolve(ADMIN, FIRST, ReportResolution.NONE, null, null, "ip");

        assertThat(actions).isEmpty();
        assertThat(status).containsEntry(FIRST, "DISMISSED").containsEntry(SECOND, "DISMISSED");
    }

    /** 이미 처리한 신고는 다시 처리하지 않는다 — 알림도 다시 가지 않는다. */
    @Test
    void refusesToResolveTwiceAndDoesNotNotifyAgain() {
        resolve.resolve(ADMIN, FIRST, ReportResolution.NONE, null, null, "ip");

        assertThatThrownBy(() -> resolve.resolve(ADMIN, SECOND, ReportResolution.HIDE_TEAM, null, null, "ip"))
                .isInstanceOfSatisfying(ReportNotResolvableException.class, rejected -> assertThat(rejected.reason())
                        .isEqualTo(ReportNotResolvableException.Reason.ALREADY_RESOLVED));
        assertThat(notified).hasSize(1);
        assertThat(actions).isEmpty();
    }

    @Test
    void hidingNeedsATeam() {
        assertThatThrownBy(() -> resolve.resolve(ADMIN, USER_REPORT, ReportResolution.HIDE_TEAM, null, null, "ip"))
                .isInstanceOfSatisfying(ReportNotResolvableException.class, rejected -> assertThat(rejected.reason())
                        .isEqualTo(ReportNotResolvableException.Reason.NO_TEAM));
        assertThatThrownBy(() -> resolve.resolve(ADMIN, UUID.randomUUID(), ReportResolution.NONE, null, null, "ip"))
                .isInstanceOf(AdminReportNotFoundException.class);
    }
}
