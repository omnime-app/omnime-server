package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;
import com.jaeychoi.omnime.domain.user.automation.AutomationMode;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.InMemoryAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.InputSourceKey;

/**
 * 카드 대신 바로 하는 일의 표와 가름 — 표에 있는 종류만, 앱의 대화에서만, 그 출처가 자동 모드일 때만, 확신이 {@code max(사용자 값, 하한)}
 * 이상일 때만. 확신을 내지 않으면 카드다.
 */
class AutoApplyTest {
    private static final UUID ME = UUID.randomUUID();

    private final InMemoryAutomationSettings stored = new InMemoryAutomationSettings();
    private final AutoApply autoApply = new AutoApply(new GetAutomationSettings(
            InMemoryUsers.with(new User(ME, Nickname.of("재영"), ZoneId.of("Asia/Seoul"))), stored));

    /**
     * 표는 기획 3절 그대로다(근무는 내 신청 칠하기만, 근무 에이전트 기획 4절). 여기 없는 종류(모임 관리·공유·초대·가입·조율 관리·모임 일정·나가기·설정·
     * 근무표의 칸·진행·근무 바꾸기)는 언제나 카드다. 메모 끝냄도 언제나
     * 카드다 — 메모는 지우면 되살릴 길이 없다(2026-10-29 사용자). 개인 근무 넣기는 새 일정 제안과 같은 판정(사람의 최소 신뢰도), 연장은 0.90,
     * 근무 시간대 저장은 설정이라 언제나 카드다(2026-11-01).
     */
    @Test
    void theTableHoldsOnlyWhatTouchesNobodyElse() {
        assertThat(AutoApply.FLOORS)
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "complete", 0.90,
                        "restore_cancelled", 0.90,
                        "poll_answer", 0.90,
                        "create_team", 0.90,
                        "roster_request", 0.90,
                        "shift_plan", 0.0,
                        "shift_overtime", 0.90));
        automatic(0.5);
        for (String kind : new String[] {
            "settings",
            "roster_cells",
            "roster_action",
            "roster_deadline",
            "roster_ask",
            "roster_swap",
            "roster_swap_answer",
            "roster_swap_decision",
            "roster_owner_alert",
            "roster_ask_answer",
            "shift_types",
            "delete_team",
            "edit_team",
            "restore_team",
            "transfer_owner",
            "team_invite",
            "join_request",
            "remove_member",
            "team_application",
            "team_apply",
            "time_poll",
            "poll_action",
            "leave_team",
            "leave_schedule",
            "share_link",
            "share_role",
            "share_remove",
            "share_stop",
            "write_memo",
            "edit_memo",
            "team_schedule_hidden",
            "finish_memo"
        }) {
            assertThat(autoApply.allows(app(), kind, Optional.of(1.0))).as(kind).isFalse();
        }
    }

    /** 문턱은 사용자 값과 종류의 하한 중 높은 쪽이다. */
    @Test
    void theBarIsTheHigherOfTheUsersMinimumAndTheFloor() {
        automatic(0.85);

        assertThat(autoApply.allows(app(), "complete", Optional.of(0.90))).isTrue();
        assertThat(autoApply.allows(app(), "complete", Optional.of(0.89))).isFalse();

        automatic(0.97);

        assertThat(autoApply.allows(app(), "complete", Optional.of(0.96)))
                .as("사용자 값이 더 높으면 그것")
                .isFalse();
        assertThat(autoApply.allows(app(), "complete", Optional.of(0.97))).isTrue();
    }

    @Test
    void manualModeNeverApplies() {
        stored.save(new AutomationSettings(ME, AutomationMode.MANUAL, Map.of(), 0.5));

        assertThat(autoApply.allows(app(), "complete", Optional.of(1.0))).isFalse();
    }

    /** 출처마다 둔 재정의를 따른다 — 일정 제안과 같은 설정이다. */
    @Test
    void followsTheModeOfThisInputSource() {
        stored.save(new AutomationSettings(
                ME, AutomationMode.AUTOMATIC, Map.of(InputSourceKey.of("voice"), AutomationMode.MANUAL), 0.5));

        assertThat(autoApply.allows(app(), "complete", Optional.of(1.0))).isTrue();
        assertThat(autoApply.allows(
                        ToolContext.root(AgentPrincipal.of(ME, AgentChannel.APP), UUID.randomUUID(), "schedule")
                                .forTurn("치과 다 했어", Optional.of("voice"), Optional.empty()),
                        "complete",
                        Optional.of(1.0)))
                .isFalse();
    }

    /**
     * 남의 글을 읽은 턴이면 표·모드·확신이 다 맞아도 카드다 — 그 글의 숨은 지시에 끌려간 일일 수 있다. 카드 닫기는 {@code READ_OTHERS_TEXT}로
     * 막히지만 막다른 길이 아니다 — 사람이 그 카드의 버튼으로 닫으면 된다고 알린다.
     */
    @Test
    void aTurnThatReadSomeoneElsesTextNeverApplies() {
        automatic(0.5);
        ToolContext turn = app();

        assertThat(autoApply.allows(turn, "complete", Optional.of(1.0))).isTrue();
        assertThat(AutoApply.refusedWhenTainted(turn, "not_dismissed")).isEmpty();

        turn.taint().mark();

        assertThat(autoApply.allows(turn, "complete", Optional.of(1.0))).isFalse();
        assertThat(autoApply.allows(turn.delegatedTo("schedule"), "complete", Optional.of(1.0)))
                .as("맡긴 쪽도 같은 턴")
                .isFalse();
        assertThat(AutoApply.refusedWhenTainted(turn, "not_dismissed")
                        .orElseThrow()
                        .notes())
                .containsEntry("not_dismissed", AutoApply.READ_OTHERS_TEXT)
                .containsEntry("user_can", AutoApply.CLOSE_IT_ON_THE_CARD);
    }

    /**
     * 낱말에 맞는 제목이 없어 대상을 뜻으로 골랐을 수 있는 턴이면 바로 하지 않는다 — "병원 지워 줘"에 치과를 짐작해 묻지 않고 지우지 않게. 남의 글
     * 표시와 달리 카드 닫기는 막지 않는다.
     */
    @Test
    void aTurnThatGuessedItsTargetNeverApplies() {
        automatic(0.5);
        ToolContext turn = app();

        turn.taint().markGuessed();

        assertThat(autoApply.allows(turn, "complete", Optional.of(1.0))).isFalse();
        assertThat(autoApply.allows(turn.delegatedTo("schedule"), "complete", Optional.of(1.0)))
                .as("맡긴 쪽도 같은 턴")
                .isFalse();
        assertThat(AutoApply.refusedWhenTainted(turn, "not_dismissed")).isEmpty();
    }

    /** 확신을 내지 않으면 카드다 — 모르면 묻는다. */
    @Test
    void noConfidenceMeansACard() {
        automatic(0.5);

        assertThat(autoApply.allows(app(), "complete", Optional.empty())).isFalse();
    }

    /** 사람이 보고 있는 앱의 대화만이다. 메신저·분석·바깥 앱은 카드다. */
    @Test
    void onlyTheAppConversationApplies() {
        automatic(0.5);

        assertThat(autoApply.allows(
                        ToolContext.root(
                                AgentPrincipal.messenger(ME, UUID.randomUUID()), UUID.randomUUID(), "messenger"),
                        "complete",
                        Optional.of(1.0)))
                .isFalse();
        for (AgentChannel channel : new AgentChannel[] {AgentChannel.ANALYSIS, AgentChannel.EXTERNAL_MCP}) {
            assertThat(autoApply.allows(
                            ToolContext.root(AgentPrincipal.of(ME, channel), UUID.randomUUID(), "schedule"),
                            "complete",
                            Optional.of(1.0)))
                    .as("%s", channel)
                    .isFalse();
        }
    }

    private void automatic(double minimumConfidence) {
        stored.save(new AutomationSettings(ME, AutomationMode.AUTOMATIC, Map.of(), minimumConfidence));
    }

    private static ToolContext app() {
        return ToolContext.root(AgentPrincipal.of(ME, AgentChannel.APP), UUID.randomUUID(), "schedule")
                .forTurn("치과 다 했어", Optional.of("text"), Optional.empty());
    }
}
