package com.jaeychoi.omnime.domain.admin.team;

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
import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

/** 숨기기는 한 번만 일어나고 한 번만 알린다. 원문 보기는 기록된다. */
class ModerateTeamTest {

    private static final Instant NOW = Instant.parse("2026-10-08T00:00:00Z");
    private static final UUID ADMIN = UUID.randomUUID();
    private static final UUID TEAM = UUID.randomUUID();
    private static final UUID OWNER = UUID.randomUUID();

    private final InMemoryAdminAuditLogRepository logs = new InMemoryAdminAuditLogRepository();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final RecordAdminAction audit = new RecordAdminAction(logs, clock);
    private final Map<UUID, Instant> hidden = new HashMap<>();
    private final List<String> effects = new ArrayList<>();
    private final AdminTeamRepository teams = new AdminTeamRepository() {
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
            return teamId.equals(TEAM) ? Optional.of(new AdminTeamOriginal(TEAM, "등산", "설명")) : Optional.empty();
        }

        @Override
        public Optional<HiddenTeam> hide(UUID teamId, Instant at) {
            if (!teamId.equals(TEAM) || hidden.containsKey(teamId)) {
                return Optional.empty();
            }
            hidden.put(teamId, at);
            return Optional.of(new HiddenTeam(teamId, OWNER, "등산", false, at));
        }

        @Override
        public Optional<HiddenTeam> unhide(UUID teamId, Instant at) {
            return hidden.remove(teamId) == null
                    ? Optional.empty()
                    : Optional.of(new HiddenTeam(teamId, OWNER, "등산", false, at));
        }

        @Override
        public boolean exists(UUID teamId) {
            return teamId.equals(TEAM);
        }
    };
    private final ModerateTeam moderate = new ModerateTeam(
            teams,
            new TeamModerationEffects() {
                @Override
                public void hidden(HiddenTeam team) {
                    effects.add("hidden");
                }

                @Override
                public void unhidden(HiddenTeam team) {
                    effects.add("unhidden");
                }
            },
            audit,
            clock);

    @Test
    void hidesOnceAndNotifiesOnce() {
        assertThat(moderate.hide(ADMIN, TEAM, "ip")).isTrue();
        assertThat(moderate.hide(ADMIN, TEAM, "ip")).isFalse();

        assertThat(effects).containsExactly("hidden");
        assertThat(logs.appended()).extracting(log -> log.action()).containsExactly(AdminAuditAction.HIDE_TEAM);
    }

    @Test
    void unhidingRestoresOnceAndIsRecorded() {
        moderate.hide(ADMIN, TEAM, "ip");

        assertThat(moderate.unhide(ADMIN, TEAM, "ip")).isTrue();
        assertThat(moderate.unhide(ADMIN, TEAM, "ip")).isFalse();

        assertThat(effects).containsExactly("hidden", "unhidden");
        assertThat(logs.appended())
                .extracting(log -> log.action())
                .containsExactly(AdminAuditAction.HIDE_TEAM, AdminAuditAction.UNHIDE_TEAM);
    }

    @Test
    void anUnknownTeamIsNotFound() {
        assertThatThrownBy(() -> moderate.hide(ADMIN, UUID.randomUUID(), "ip"))
                .isInstanceOf(AdminTeamNotFoundException.class);
        assertThatThrownBy(() -> moderate.unhide(ADMIN, UUID.randomUUID(), "ip"))
                .isInstanceOf(AdminTeamNotFoundException.class);
    }

    @Test
    void openingTheOriginalIsRecorded() {
        AdminTeamOriginal original = new GetAdminTeam(teams, audit, clock).original(ADMIN, TEAM, "ip");

        assertThat(original.name()).isEqualTo("등산");
        assertThat(logs.appended()).singleElement().satisfies(log -> {
            assertThat(log.action()).isEqualTo(AdminAuditAction.VIEW_TEAM_ORIGINAL);
            assertThat(log.targetId()).isEqualTo(TEAM);
        });
    }
}
