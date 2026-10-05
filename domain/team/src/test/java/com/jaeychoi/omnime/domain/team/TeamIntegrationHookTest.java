package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.manage.TeamMemberNotFoundException;

/**
 * 모임 수명이 모임에 붙은 메신저 연동에 알리는 자리(2026-10-05 연동 모임 서버 설계 11절) — 넘기기·종료·완전 삭제는 해제, 되살리기는
 * 다시 읽기. 삭제(삭제 대기)는 알리지 않는다 — 모임 상태만으로 멈춘다.
 */
class TeamIntegrationHookTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();
    private final UUID member = UUID.randomUUID();

    @Test
    void transferringOwnershipDisconnectsTheTeamsIntegrations() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        world.joinWithToken(member, team);

        world.transfer.transfer(owner, team, member);

        assertThat(world.integrations.calls).containsExactly("ownerChanged:" + team);
    }

    /** 넘기기가 실패하면 연동은 그대로다 — 같은 트랜잭션 안에서 부른다. */
    @Test
    void aFailedTransferLeavesTheIntegrationsAlone() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();

        assertThatThrownBy(() -> world.transfer.transfer(owner, team, UUID.randomUUID()))
                .isInstanceOf(TeamMemberNotFoundException.class);
        assertThat(world.integrations.calls).isEmpty();
    }

    @Test
    void endingDisconnectsAndPurgingDisconnectsBeforeTheRowGoes() {
        Instant endsAt = world.clock.instant().plus(Duration.ofDays(10));
        UUID team = world.create
                .create(
                        owner,
                        new TeamDraft("제주 여행", null, null, "#FF8A00", null, JoinPolicy.AUTO, endsAt, EndPolicy.DELETE))
                .team()
                .id();
        world.clock.advance(Duration.ofDays(10));

        world.lifecycle.endDue(100);
        world.clock.advance(Duration.ofDays(7));
        world.lifecycle.purgeDue(100);

        assertThat(world.integrations.calls).containsExactly("ended:" + team, "purged:" + team);
    }

    @Test
    void deletingOnlyPausesAndRestoringResumes() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();

        world.delete.delete(owner, team);
        assertThat(world.integrations.calls).as("삭제 대기는 모임 상태만으로 멈춘다").isEmpty();

        world.restore.restore(owner, team);
        assertThat(world.integrations.calls).containsExactly("restored:" + team);
    }
}
