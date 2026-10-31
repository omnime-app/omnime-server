package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.link.GetScheduleSharing;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ScheduleSharing;
import com.jaeychoi.omnime.domain.schedule.sharing.link.SharedMember;

import lombok.RequiredArgsConstructor;

/**
 * 개인 일정 공유 도구들이 함께 쓰는 창구 — 앱의 공유 화면과 같은 {@link GetScheduleSharing}으로 내 일정인지 미리 보고, 확인 카드를 남긴다.
 * 공유를 관리하는 것은 앱에서도 소유자뿐이다. 사람은 이름으로만 오가고 나와 차단 사이인 사람은 목록에도 이름 맞추기에도 없다(앱은 그
 * 이름을 지운다). 실행할 때는 그 유스케이스가 누른 사람으로 다시 검사한다.
 */
@RequiredArgsConstructor
public final class ShareDesk {
    /** 모델에게 돌려주는 까닭. 공유는 일정 주인만 관리한다. */
    static final String NOT_OWNER = "NOT_SCHEDULE_OWNER";
    /** 모임 일정은 공유하지 않는다 — 사람은 모임의 요청·신청으로 들어온다. */
    static final String TEAM_SCHEDULE = "TEAM_SCHEDULE_NOT_SHAREABLE";

    /**
     * 모임 일정의 막힘에 붙이는 덧말 — "나만 고칠 수 있게"는 공유가 아니라 모임 일정의 참여자 편집 설정이다. 실측 10-31: 모임 일정을 공유 목록으로
     * 보다가 막혀 아무 카드도 없이 끝났다.
     */
    static ToolOutput teamScheduleRefusal(String noteKey) {
        return new ToolOutput(
                List.of(),
                Map.of(
                        noteKey,
                        TEAM_SCHEDULE,
                        "instead",
                        "who may edit a group schedule is a setting: propose_update with participants_can_edit"));
    }
    /** 요금제가 그 자리(보기만·체크만·편집)를 내어 주지 않는다 — 앱은 402 {@code SHARE_OPTION_LIMIT}이다. */
    static final String ROLE_NOT_IN_PLAN = "SHARE_ROLE_NOT_IN_PLAN";

    private final GetScheduleSharing getScheduleSharing;
    private final ViewSchedule viewSchedule;
    private final BlockedPeople blockedPeople;
    private final Supplier<PendingActions> actions;

    /**
     * 내가 주인인 일정의 공유. 보이지만 주인이 아니면 비어 있다.
     *
     * @param others 나 말고 함께하는 사람(차단 사이는 빠진다), 이름 순서는 공유 화면과 같다
     */
    record Owned(UUID scheduleId, String title, ScheduleSharing sharing, Map<UUID, String> others) {
        boolean ofTeam() {
            return sharing.access().teamPlace().isPresent();
        }

        /** 요금제가 이 자리를 내어 주는가 — 앱의 공유 화면이 그리는 목록과 같다({@code SharingAllowance#requireRole}). */
        boolean allows(ScheduleRole role) {
            return sharing.allowance() != null
                    && sharing.allowance().shareRoles().contains(role);
        }

        /** 함께하는 사람이나 켜진 링크가 있다(공유 중). 차단 사이인 사람도 센다 — 멈추기는 그 사람도 뺀다. */
        boolean isShared() {
            return sharing.people().size() > 1 || !sharing.links().isEmpty();
        }
    }

    Optional<Owned> owned(ToolContext context, UUID scheduleId) {
        UUID me = context.principal().userId();
        ScheduleSharing sharing;
        String title;
        try {
            sharing = getScheduleSharing.get(me, scheduleId);
            title = viewSchedule.view(me, scheduleId).schedule().title();
        } catch (ScheduleNotFoundException hidden) {
            return Optional.empty();
        }
        if (!sharing.access().isOwner()) {
            return Optional.empty();
        }
        Set<UUID> blocked = blockedPeople.of(me);
        Map<UUID, String> others = new LinkedHashMap<>();
        for (SharedMember person : sharing.people()) {
            if (!person.userId().equals(me) && !blocked.contains(person.userId())) {
                others.put(person.userId(), person.nickname() == null ? "" : person.nickname());
            }
        }
        return Optional.of(new Owned(scheduleId, title == null ? "" : title, sharing, others));
    }

    ToolOutput offer(ToolContext context, String kind, ObjectNode payload, String summary) {
        return ActionCards.offer(actions.get(), context, kind, payload, summary);
    }

    /** 모델이 말하는 자리 이름 — 앱의 자리 고르기와 같은 셋이다. 주인 자리는 줄 수 없다. */
    static ScheduleRole roleOf(String said) {
        return switch (said == null ? "" : said.strip().toUpperCase(java.util.Locale.ROOT)) {
            case "VIEW" -> ScheduleRole.VIEWER;
            case "CHECK" -> ScheduleRole.CHECKER;
            case "EDIT" -> ScheduleRole.EDITOR;
            default -> throw ToolRejectedException.invalidInput("role must be VIEW, CHECK or EDIT");
        };
    }

    /** 카드 한 줄에 쓰는 자리 이름. */
    static String labelOf(ScheduleRole role) {
        return switch (role) {
            case EDITOR -> "편집";
            case CHECKER -> "체크만";
            default -> "보기만";
        };
    }
}
