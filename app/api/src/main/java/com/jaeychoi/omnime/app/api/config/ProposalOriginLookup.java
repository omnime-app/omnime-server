package com.jaeychoi.omnime.app.api.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.message.ReceivedMessage;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessageRepository;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.RoomOrigin;
import com.jaeychoi.omnime.domain.interpretation.job.RoomPost;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;

import lombok.RequiredArgsConstructor;

/**
 * 수락된 제안이 어느 대화의 어느 메시지에서 나왔는지 되짚는다.
 *
 * <p>제안 자신은 출처를 들고 있지 않다. 아는 것은 해석 잡이고, 잡이 연동·방을 들며 말마다 받아 둔 메시지를
 * 가리킨다. 그 메시지가 제공자 안의 메시지 id를 든다. 세 도메인에 걸친 조회라 엮는 자리는 {@code app:api}다 —
 * {@link InterpretationProvenanceLookup}이 근거 자산을 모으는 것과 같은 이유다.
 *
 * <p><b>못 찾으면 비운다.</b> 직접 넣은 입력에는 가리킬 메시지가 없고, 연동이 지워진 뒤에는 방 이름도
 * 사라진다. 어느 쪽이든 일정 확정을 막을 이유가 아니므로 출처만 비운 채 진행한다.
 */
@RequiredArgsConstructor
public class ProposalOriginLookup implements ProposalRequestLookup {

    private final InterpretationJobRepository jobs;
    private final ScheduleProposalRepository proposals;
    private final ReceivedMessageRepository receivedMessages;
    private final IntegrationRoomRepository rooms;

    ScheduleOrigin of(ScheduleProposal proposal) {
        return findJob(proposal)
                .flatMap(this::originOf)
                .or(() -> teamCopyOf(proposal))
                .orElseGet(ScheduleOrigin::none);
    }

    /**
     * 잡을 찾지 못한 모임 제안(연동이 해제돼 잡이 지워졌다)은 제안에 남긴 사본으로 출처를
     * 적는다 — 메신저·방 id·방 이름. 메시지 id는 잡에만 있어 비운다.
     */
    private static Optional<ScheduleOrigin> teamCopyOf(ScheduleProposal proposal) {
        if (!proposal.ofTeam() || proposal.team().providerKey() == null) {
            return Optional.empty();
        }
        return Optional.of(new ScheduleOrigin(
                proposal.team().providerKey(),
                proposal.team().roomId(),
                proposal.team().roomName(),
                null));
    }

    /**
     * 이 제안을 낳은 요청. 인박스에서 <b>다시 보내려면</b> 필요하다 — 재시도는 제안이 아니라 요청에
     * 거는 것이고, 제안은 자기가 어느 요청에서 나왔는지 모른다.
     *
     * <p>못 찾으면 비운다. 요청이 지워졌거나 아주 오래된 제안이면 다시 보낼 수단이 없을 뿐이다.
     */
    @Override
    public Optional<UUID> requestIdOf(ScheduleProposal proposal) {
        return findJob(proposal).map(InterpretationJob::id);
    }

    /**
     * 목록 한 페이지분의 요청 상태.
     *
     * <p><b>"이미 다시 보냈나"는 한 번만 묻는다.</b> 제안마다 물으면 인박스 한 번이 N+1이 되고, 그
     * 조회는 이미 그렇게 쓰라고 목록을 받는다({@code findAlreadyRetried}).
     *
     * <p><b>판정은 기록 화면과 같은 식이어야 한다</b> — 끝난 요청이고, 그 자체가 재시도가 아니며,
     * 아직 다시 보내지 않았을 때만 참이다. 한쪽만 고치면 같은 "다시 보내기"가 화면에 따라 되고
     * 안 되는 상태로 돌아간다.
     */
    @Override
    public Map<UUID, ProposalRequestState> requestStatesByProposal(UUID userId, List<ScheduleProposal> proposals) {
        Map<UUID, InterpretationJob> jobByProposal = new LinkedHashMap<>();
        for (ScheduleProposal proposal : proposals) {
            findJob(proposal).ifPresent(job -> jobByProposal.put(proposal.id(), job));
        }
        if (jobByProposal.isEmpty()) {
            return Map.of();
        }
        Set<UUID> alreadyRetried = jobs.findAlreadyRetried(
                userId,
                jobByProposal.values().stream().map(InterpretationJob::id).toList());

        Map<UUID, ProposalRequestState> states = new LinkedHashMap<>();
        jobByProposal.forEach((proposalId, job) -> states.put(
                proposalId,
                new ProposalRequestState(
                        job.id(),
                        job.status().terminal() && job.retriedFromJobId() == null && !alreadyRetried.contains(job.id()),
                        job.acceptsRenames())));
        return states;
    }

    @Override
    public Map<UUID, UUID> ownRequestIdsByProposal(UUID userId, List<ScheduleProposal> proposals) {
        Map<UUID, UUID> ids = new LinkedHashMap<>();
        for (ScheduleProposal proposal : proposals) {
            // 잡은 제안을 받은 사람(모임 제안이면 연동한 사람)의 것이다. 그 사람이 아니면 묻지도 않는다.
            if (proposal.userId().equals(userId)) {
                findJob(proposal).ifPresent(job -> ids.put(proposal.id(), job.id()));
            }
        }
        return ids;
    }

    /**
     * 묶음 전체를 후보로 넘긴다. 잡은 묶음의 첫 제안만 가리키므로, 사진 한 장에서 나온 다섯 건 중
     * 셋째를 수락하면 자기 id로는 잡에 닿지 못한다.
     */
    private Optional<InterpretationJob> findJob(ScheduleProposal proposal) {
        // 모임 제안은 개인 조회에 잡히지 않는다(team_id IS NULL). 묶음은 모임 쪽으로 넓힌다 — 잡은 여전히 연동한 사람의 것이다.
        // AI 대화에서 모임을 골라 요청한 제안은 개인 조회에 남아 있어 묶음도 개인 쪽에서 찾는다.
        List<ScheduleProposal> members = proposal.team().shared()
                ? proposals.findTeamGroupMembers(proposal.team().teamId(), proposal.id())
                : proposals.findGroupMembers(proposal.userId(), List.of(proposal.id()));
        List<UUID> candidates = members.stream().map(ScheduleProposal::id).toList();
        return jobs.findByUserIdAndInterpretationIdIn(proposal.userId(), candidates);
    }

    private Optional<ScheduleOrigin> originOf(InterpretationJob job) {
        RoomOrigin room = job.roomOrigin();
        if (room == null) {
            // 공유하기에는 가리킬 메시지가 없지만 밖에서 왔다는 것은 안다. 셋을 한 덩어리로 묶어 두면
            // 방과 메시지가 없다는 이유로 아는 것까지 함께 버린다. 앱 안 입력에는 그것조차 없다 — 음성도
            // 앱 안에서 말한 것이라 여기 남길 출처가 없다.
            return InterpretationSource.of(job.inputSource()).isShare()
                    ? Optional.of(new ScheduleOrigin(InterpretationSource.SHARE, null, null, null))
                    : Optional.empty();
        }
        return Optional.of(new ScheduleOrigin(
                job.inputSource(),
                room.externalRoomId(),
                channelNameOf(room),
                lastMessageIdOf(job).orElse(null)));
    }

    /**
     * 요청이 가리키는 메시지 — <b>마지막 말</b>이다. 방 묶음은 여러 사람이 주고받은 끝에 결론이 나므로 마지막 말이 그 결론에 가장
     * 가깝다. 어느 말에서 나온 제안인지 말마다 가르는 것은 묶음을 조각으로 나눠 읽는 다음 단계의 일이다. 받아 둔 메시지가 지워졌으면
     * 비운다 — 방은 여전히 안다.
     */
    private Optional<String> lastMessageIdOf(InterpretationJob job) {
        return job.messages().reversed().stream()
                .map(InterpretationMessage::post)
                .filter(Objects::nonNull)
                .map(RoomPost::receivedMessageId)
                .findFirst()
                .flatMap(receivedMessages::findById)
                .map(ReceivedMessage::externalMessageId);
    }

    /**
     * 방 이름은 사용자가 고른 방에서만 온다. 제공자에게 다시 묻지 않는 이유는 수락이 외부 호출 하나를
     * 더 기다릴 이유가 없고, 이름을 못 찾아도 어느 방인지는 그대로 남기 때문이다.
     */
    private String channelNameOf(RoomOrigin room) {
        return rooms.findAllByConnectionId(room.connectionId()).stream()
                .filter(each -> each.externalId().equals(room.externalRoomId()))
                .findFirst()
                .map(IntegrationRoom::name)
                .orElse(null);
    }
}
