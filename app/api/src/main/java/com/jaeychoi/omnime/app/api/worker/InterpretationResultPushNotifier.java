package com.jaeychoi.omnime.app.api.worker;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.annotation.PostConstruct;

import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.config.QuotedTitle;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.action.PendingActionStore;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEvent;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventSubscriber;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventType;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;
import com.jaeychoi.omnime.domain.interpretation.job.JobAnswers;
import com.jaeychoi.omnime.domain.interpretation.job.ListRequestProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewRepository;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMembership;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 해석이 끝나면 그 사람에게 푸시로 알린다. {@code domain:interpretation}과 {@code domain:notification}을
 * 엮는 유일한 지점이고, 두 모듈은 서로를 알지 못한다.
 *
 * <p><b>{@code INTERPRETATION_COMPLETED} 하나만 듣는다.</b> 제안마다 나가는
 * {@code proposal.created}는 사진 한 장에서 일정 셋을 찾으면 세 번 나가는데, 그것은 화면을 갱신하라는
 * 신호이지 사람을 부르는 소식이 아니다. 완료 사건은 성공·빈손·실패 어느 길로 끝나도 잡당 정확히 한 번
 * 나가므로, 무엇을 한 통으로 볼지가 여기서 저절로 정해진다.
 *
 * <p>사건에는 본문이 없어서 잡을 다시 읽는다. 무엇이라고 알릴지는 <b>끝난 상태</b>가 정하고, 제안을 냈으면
 * <b>그 제안이 자동으로 들어갔는지</b>도 본다. 둘 다 발행 직전에 이미 저장돼 있다.
 *
 * <p><b>모임 연동에서 일정을 찾으면 그 모임 멤버 모두에게 알린다</b>(2026-10-05 연동 모임 서버 설계 10절) — 확인을 기다리는 모임
 * 제안이 생겼을 때만. 갈래는 "모임"({@link NotificationCategory#TEAM})이고 제목은 모임 이름, 본문은 "{메신저}의 ‘{방}’에서
 * ‘{제목}’ 일정을 찾았어요"다. 자동으로 모임 일정을 만들었으면 찾음 알림은 없다 — 모임 일정의 참여 요청 알림이 간다.
 *
 * <p><b>연동에서 흘러들어온 잡담은 알리지 않는다.</b> 메신저를 물리면 빈손으로 끝나는 잡이 대다수라,
 * 그것까지 보내면 사용자는 하루 종일 "일정을 찾지 못했어요"를 받는다. 사용자가 스스로 보낸 요청은
 * 반대다 — 기다리는 사람이 있으므로 빈손도 결과다.
 *
 * <p>{@code worker} 패키지에 있지만 {@code omnime.worker.enabled}로 끄지 않는다. 이 구독은 워커가 아니라
 * <b>발송이 나가는 프로세스</b>에 있어야 하고, 워커를 떼어낸 뒤 양쪽이 함께 구독하더라도 발송 원장이
 * 한 통만 통과시킨다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InterpretationResultPushNotifier {
    private static final String ANSWERED_TITLE = "Omni가 답했어요";
    /** 말 답을 알림에 싣는 길이. 잠긴 화면 두 줄 남짓이다. */
    private static final int ANSWER_PREVIEW_LENGTH = 60;

    private final InterpretationEventSubscriber events;
    private final InterpretationJobRepository jobs;
    private final SendPushNotification sendPush;
    /** 제안 없이 끝난 DONE이 달력에 물은 말의 답인지, 대화에서 카드를 닫기만 한 것인지 가른다. */
    private final CalendarViewRepository views;
    /** 제안을 낸 요청이 무엇을 자동으로 반영했고 무엇이 확인을 기다리는지. 대화·기록과 같은 묶음으로 읽는다. */
    private final ListRequestProposals requestProposals;
    /** 모임 제안 — 잡이 가리키는 첫 제안에서 묶음 전체로. */
    private final ScheduleProposalRepository proposals;
    /** 모임 이름·상태·멤버. */
    private final TeamDirectory teams;
    /** 메신저 이름(카드와 같은 "Slack"). */
    private final IntegrationProviderRepository providers;
    /** Omni의 말 답 — 제안 없이 말로만 답한 턴. */
    private final JobAnswers answers;
    /** Omni가 남긴 확인 카드(모임 만들기 등)와 이 턴이 닫은 앞 카드. */
    private final PendingActionStore actions;

    @PostConstruct
    void start() {
        events.subscribe(this::notifyOf);
    }

    /**
     * 사건 하나를 알림으로 옮긴다.
     *
     * <p>여기서 예외를 올리면 구독 자체가 세워져 그다음 사건이 전부 조용해진다. 알림 한 통을 놓치는
     * 것과 알림이 통째로 멈추는 것은 크기가 다르다.
     */
    void notifyOf(InterpretationEvent event) {
        if (event.type() != InterpretationEventType.INTERPRETATION_COMPLETED || event.jobId() == null) {
            return;
        }
        try {
            jobs.findById(event.jobId()).ifPresent(job -> send(job, event));
        } catch (RuntimeException unavailable) {
            log.warn("interpretation result push skipped: {}", unavailable.toString());
        }
    }

    private void send(InterpretationJob job, InterpretationEvent event) {
        if (job.roomOrigin() != null && job.roomOrigin().fromTeam()) {
            sendToTeam(job, job.roomOrigin().teamId());
            return;
        }
        if (!InterpretationSource.userSubmittedValues().contains(job.inputSource())) {
            // 메신저 연동은 모두 모임에 붙는다. 모임에 붙지 않은 메신저 잡(지난 잡)은 알릴 사람이 없다.
            return;
        }
        NotificationCategory category = NotificationCategory.REQUESTED_ANALYSIS;
        copyFor(job, category)
                .ifPresent(copy -> sendPush.send(
                        job.userId(),
                        category,
                        NotificationKey.interpretationResult(category, job.id()),
                        new PushNotification(copy.title(), copy.body(), payload(event))));
    }

    /**
     * 모임 연동의 잡이 확인을 기다리는 모임 제안을 남겼으면 그 모임 멤버 모두(모임장 포함)에게 알린다. 받는 사람이 "모임" 알림을
     * 껐으면 발송 쪽이 거른다. 진행 중이 아닌 모임(삭제 대기·끝남)에는 보내지 않는다 — 목록에서도 숨는다. 누르면 모임 화면으로 간다
     * ({@code type=team_proposal_found}, {@code teamId}).
     */
    private void sendToTeam(InterpretationJob job, UUID teamId) {
        if (job.status() != InterpretationJobStatus.DONE || job.interpretationId() == null) {
            return;
        }
        List<ScheduleProposal> pending = proposals.findTeamGroupMembers(teamId, job.interpretationId()).stream()
                .filter(proposal -> proposal.status() == ProposalStatus.PENDING)
                .toList();
        if (pending.isEmpty() || teams.statusOf(teamId).orElse(null) != TeamLifecycle.ACTIVE) {
            return;
        }
        TeamCard team = teams.cardsOf(List.of(teamId)).get(teamId);
        if (team == null) {
            return;
        }
        PushNotification notification =
                new PushNotification(teamTitleOf(team), teamBodyOf(job, pending) + ".", teamPayload(teamId));
        NotificationKey key = NotificationKey.team(teamId, "proposal:" + job.id(), job.createdAt());
        for (TeamMembership member : teams.membersOf(teamId)) {
            try {
                sendPush.send(member.userId(), NotificationCategory.TEAM, key, notification);
            } catch (RuntimeException failed) {
                // 한 사람의 실패가 다른 멤버의 알림을 막지 않는다.
                log.warn("team proposal push to a member skipped: {}", failed.toString());
            }
        }
    }

    /** 제목은 모임 이름이다 — 다른 모임 알림과 같다. */
    private static String teamTitleOf(TeamCard team) {
        return team.name() == null || team.name().isBlank() ? "모임" : team.name();
    }

    /**
     * "{메신저}의 ‘{방}’에서 ‘{제목}’ 일정을 찾았어요"(2026-10-05 사용자 확정). 방 이름은 저장된 그대로 따옴표 안에 넣는다. 방
     * 이름을 모르면 "{메신저}에서", 제목이 없으면 개수로 말한다. 여럿이면 첫 제목 뒤에 "외 N개"를 붙인다.
     */
    private String teamBodyOf(InterpretationJob job, List<ScheduleProposal> pending) {
        ScheduleProposal first = pending.getFirst();
        String providerKey = first.team().providerKey() != null ? first.team().providerKey() : job.inputSource();
        String messenger = providers
                .findByKey(providerKey)
                .map(provider -> provider.displayName())
                .orElse(providerKey);
        String roomName = first.team().roomName();
        String where = roomName == null || roomName.isBlank()
                ? messenger + "에서"
                : messenger + "의 " + new QuotedTitle(roomName).quoted() + "에서";
        QuotedTitle title = new QuotedTitle(first.proposedSchedule().title());
        if (title.isBlank()) {
            return where + " 일정 " + pending.size() + "개를 찾았어요";
        }
        String what = pending.size() == 1 ? title.quoted() : title.quoted() + " 외 " + (pending.size() - 1) + "개";
        return where + " " + what + " 일정을 찾았어요";
    }

    private static Map<String, String> teamPayload(UUID teamId) {
        Map<String, String> data = new LinkedHashMap<>();
        data.put("type", "team_proposal_found");
        data.put("teamId", teamId.toString());
        return data;
    }

    /**
     * 무엇이라고 알릴지. <b>비어 있으면 알리지 않는다.</b>
     *
     * <p>찾은 것이 있으면 <b>한 일을 그대로 말한다</b>(2026-09-29 결정). 보내기 직전에 그 요청의 제안을 읽어 자동으로 반영한 것과
     * 확인을 기다리는 것을 센다 — 자동으로 넣은 것을 "분석이 끝났어요"로 알리면 할 일이 남은 알림처럼 읽히고, 눌러 들어가면 제안
     * 모음이 비어 있다. 제안은 잡을 끝내기 전에 저장되므로 완료 사건이 나갈 때 이미 있다.
     */
    private Optional<Copy> copyFor(InterpretationJob job, NotificationCategory category) {
        if (job.purpose() == InterpretationPurpose.ANALYZE) {
            return analysisCopyFor(job);
        }
        // 제안도 보기의 답도 없는 DONE은 Omni가 말이나 확인 카드로 답한 턴이다 — 사용자가 대화를 떠났으면 답이 왔다는 것을 알린다
        // ({@link #answeredCopyFor}). 보기의 답 문구("물어보신 일정을 찾아봤어요")를 보내면 묻지도 않은 것을 찾았다고 말한다. 답·카드·보기는
        // 잡을 끝내기 전에 남으므로 완료 사건이 나갈 때 이미 있다.
        if (job.status() == InterpretationJobStatus.DONE
                && job.interpretationId() == null
                && !views.answered(job.id())) {
            return answeredCopyFor(job);
        }
        return switch (job.status()) {
                // 제안 없이 끝난 DONE은 달력에 물은 말의 답뿐이다(맞은 일정이 없어도 답이다). "일정을 찾았어요"라고 하면 0개일 때 틀린
                // 말이 된다 — 한 일을 그대로 말하고, 결과는 AI 화면에서 본다(2026-09-28 결정).
            case DONE -> Optional.of(
                    job.interpretationId() == null ? new Copy("분석이 끝났어요", "물어보신 일정을 찾아봤어요.") : proposedCopyFor(job));
            case NO_SCHEDULE -> Optional.of(new Copy("분석이 끝났어요", "보내신 내용에서 일정을 찾지 못했어요."));
            case FAILED -> Optional.of(new Copy("분석을 마치지 못했어요", "잠시 후 다시 시도해 주세요."));
            case PENDING, RUNNING, HELD, WAITING -> Optional.empty();
        };
    }

    /**
     * 제안 없이 Omni가 답한 턴의 알림(2026-10-28 실기기: 대화를 떠난 사이 말로만 답한 턴·확인 카드만 남긴 턴은 알림이 없었다). 제목은 "Omni가
     * 답했어요"다.
     *
     * <ul>
     *   <li>확인 카드를 남겼으면 할 일이 있다 — "확인할 일이 있어요."(여럿이면 개수). 말 답이 함께 있어도 카드가 먼저다
     *   <li>카드 없이 앞 카드를 닫기만 한 턴("그거 넣지 마")은 알리지 않는다 — 사용자가 대화 안에서 직접 한 일이다
     *   <li>말로만 답했으면 답의 첫 줄(60자에서 자르고 "…"). 잠긴 화면에 뜨는 정도는 제안 제목을 싣는 다른 알림과 같다. 답이 비었으면
     *       "답을 확인해 주세요."
     * </ul>
     */
    private Optional<Copy> answeredCopyFor(InterpretationJob job) {
        List<UUID> request = List.of(job.id());
        long cards = actions.ofRequests(job.userId(), request).stream()
                .filter(action -> action.status() == PendingAction.Status.PENDING)
                .count();
        if (cards > 0) {
            return Optional.of(new Copy(
                    ANSWERED_TITLE,
                    cards == 1 ? "확인할 일이 있어요. 눌러서 확인해 주세요." : "확인할 일이 " + cards + "개 있어요. 눌러서 확인해 주세요."));
        }
        boolean closedCards = !proposals.findDismissedBy(job.userId(), request).isEmpty()
                || !actions.closedBy(job.userId(), request).isEmpty();
        if (closedCards) {
            return Optional.empty();
        }
        Optional<String> said =
                Optional.ofNullable(answers.answersOf(job.userId(), request).get(job.id()));
        if (said.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Copy(ANSWERED_TITLE, firstLineOf(said.get())));
    }

    /** 답의 첫 줄. 길면 자르고 말줄임표를 붙인다. 글자는 코드 포인트로 센다 — 이모지를 반으로 가르지 않는다. */
    static String firstLineOf(String answer) {
        String line = answer.strip().lines().findFirst().orElse("").strip();
        if (line.isEmpty()) {
            return "답을 확인해 주세요.";
        }
        if (line.codePointCount(0, line.length()) <= ANSWER_PREVIEW_LENGTH) {
            return line;
        }
        return line.substring(0, line.offsetByCodePoints(0, ANSWER_PREVIEW_LENGTH))
                        .stripTrailing() + "…";
    }

    /**
     * 제안을 낸 요청의 알림. 자동으로 반영한 것({@code ACCEPTED})과 확인을 기다리는 것({@code PENDING})을 세고, 반영한 것의 조치로
     * 말을 고른다. 이름은 대화의 접힌 줄과 같이 제안 초안의 제목이다(변경·취소면 가리키던 이름). 이름이 없으면 개수로 말한다.
     */
    private Copy proposedCopyFor(InterpretationJob job) {
        List<ScheduleProposal> proposals =
                requestProposals.byRequest(job.userId(), List.of(job)).getOrDefault(job.id(), List.of());
        List<ScheduleProposal> applied = proposals.stream()
                .filter(proposal -> proposal.status() == ProposalStatus.ACCEPTED)
                .toList();
        long pending = proposals.stream()
                .filter(proposal -> proposal.status() == ProposalStatus.PENDING)
                .count();
        if (applied.isEmpty()) {
            return new Copy("일정을 찾았어요", "확인하고 넣을 것을 골라 주세요.");
        }
        Applied done = Applied.of(applied);
        QuotedTitle title = applied.size() == 1
                ? new QuotedTitle(applied.getFirst().proposedSchedule().title())
                : new QuotedTitle(null);
        String what = title.isBlank() ? "일정 " + applied.size() + "개를" : title.withObjectParticle();
        if (pending > 0) {
            return new Copy(done.title, applied.size() + "개를 " + done.past + "고, " + pending + "개는 확인이 필요해요.");
        }
        if (done == Applied.MIXED) {
            return new Copy(done.title, applied.size() + "개를 반영했어요.");
        }
        return new Copy(done.title, what + (done == Applied.PUT ? " 캘린더에 " : " ") + done.past + "어요.");
    }

    /** 자동으로 반영한 것이 한 일. 섞였으면 뭉뚱그려 "반영했다"고 말한다. */
    private enum Applied {
        PUT("일정을 넣었어요", "넣었"),
        CHANGED("일정을 바꿨어요", "바꿨"),
        REMOVED("일정을 지웠어요", "지웠"),
        MIXED("일정을 반영했어요", "반영했");

        private final String title;
        private final String past;

        Applied(String title, String past) {
            this.title = title;
            this.past = past;
        }

        static Applied of(List<ScheduleProposal> applied) {
            Set<Applied> kinds =
                    applied.stream().map(proposal -> of(proposal.type())).collect(Collectors.toSet());
            return kinds.size() == 1 ? kinds.iterator().next() : MIXED;
        }

        /** 하위 작업·코스를 고친 것은 있는 일정을 바꾼 것이다. */
        private static Applied of(ProposalType type) {
            return switch (type) {
                case CREATE -> PUT;
                case UPDATE, ADD_STEPS, EDIT_STEPS, EDIT_COURSE -> CHANGED;
                case CANCEL -> REMOVED;
                    // 참여 답은 저절로 반영되지 않는다(늘 확인 받는다) — 여기 오지 않는다.
                case ANSWER_INVITE -> CHANGED;
            };
        }
    }

    /**
     * 일정 하나를 분석한 잡의 알림.
     *
     * <p><b>한 일을 그대로 말한다.</b> 사용자가 부탁한 것은 "이 일정을 봐 달라"이지 "일정을 찾아 달라"가 아닌데, 해석 잡의
     * 문구를 그대로 쓰면 "보내신 내용에서 일정을 찾았어요"가 뜬다. 무엇을 부탁했는지와 무엇을 받았는지가 어긋나면 사용자는 엉뚱한
     * 것이 만들어진 줄 안다.
     *
     * <p>연동에서 흘러들어오는 일이 없다 — 이 잡은 사용자가 일정을 열어 눌러야만 생긴다.
     */
    private static Optional<Copy> analysisCopyFor(InterpretationJob job) {
        return switch (job.status()) {
            case DONE -> Optional.of(new Copy("분석이 끝났어요", "제안을 확인하고 반영할 것을 골라 주세요."));
            case NO_SCHEDULE -> Optional.of(new Copy("분석이 끝났어요", "이 일정에서 제안할 것을 찾지 못했어요."));
            case FAILED -> Optional.of(new Copy("분석을 마치지 못했어요", "잠시 후 다시 시도해 주세요."));
            case PENDING, RUNNING, HELD, WAITING -> Optional.empty();
        };
    }

    /**
     * 앱이 눌렀을 때 어디로 갈지 정하는 값. <b>SSE가 싣는 것과 같은 이름을 쓴다</b> — 같은 사건이
     * 경로에 따라 다른 모양으로 도착하면 앱은 그것을 두 번 배워야 한다.
     *
     * <p>본문은 싣지 않는다. 알림은 잠긴 화면에도 뜨고, 받은 쪽이 자기 권한으로 다시 조회하면 된다.
     */
    private static Map<String, String> payload(InterpretationEvent event) {
        Map<String, String> data = new LinkedHashMap<>();
        data.put("type", event.type().wireName());
        data.put("jobId", event.jobId().toString());
        if (event.interpretationId() != null) {
            data.put("interpretationId", event.interpretationId().toString());
        }
        return data;
    }

    private record Copy(String title, String body) {}
}
