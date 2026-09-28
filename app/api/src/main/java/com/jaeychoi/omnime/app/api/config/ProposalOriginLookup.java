package com.jaeychoi.omnime.app.api.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessageOrigin;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessageOriginLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;

import lombok.RequiredArgsConstructor;

/**
 * 수락된 제안이 어느 대화의 어느 메시지에서 나왔는지 되짚는다.
 *
 * <p>제안 자신은 출처를 들고 있지 않다. 아는 것은 해석 잡이고, 잡은 받아 둔 메시지를 가리키며, 그
 * 메시지가 방과 제공자 안의 메시지 id를 든다. 세 도메인에 걸친 조회라 엮는 자리는 {@code app:api}다 —
 * {@link InterpretationProvenanceLookup}이 근거 자산을 모으는 것과 같은 이유다.
 *
 * <p><b>못 찾으면 비운다.</b> 직접 넣은 입력에는 가리킬 메시지가 없고, 연동이 지워진 뒤에는 방 이름도
 * 사라진다. 어느 쪽이든 일정 확정을 막을 이유가 아니므로 출처만 비운 채 진행한다.
 */
@RequiredArgsConstructor
public class ProposalOriginLookup implements ProposalRequestLookup, InterpretationMessageOriginLookup {

    private final InterpretationJobRepository jobs;
    private final ScheduleProposalRepository proposals;
    private final ReceivedMessageRepository receivedMessages;
    private final IntegrationRoomRepository rooms;

    /**
     * 해석 <b>중에</b> 이 요청이 어느 연동의 어느 방에서 왔는지. 수락 시점의 {@link #of}가 걷는
     * 길의 앞부분만 걷는다 — 방 이름은 화면에 쓰는 값이라 여기서는 묻지 않는다. 판정은 이름이 아니라
     * id로 한다.
     */
    @Override
    public Optional<InterpretationMessageOrigin> originOf(UUID sourceMessageId) {
        // 같은 행이 연동 id와 방 id를 함께 든다. 따로 물으면 같은 행을 두 번 읽는다.
        return receivedMessages
                .findById(sourceMessageId)
                .map(message -> new InterpretationMessageOrigin(
                        message.connectionId(), message.externalRoomId(), message.occurredAt()));
    }

    ScheduleOrigin of(ScheduleProposal proposal) {
        return findJob(proposal).flatMap(this::originOf).orElseGet(ScheduleOrigin::none);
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

    /**
     * 묶음 전체를 후보로 넘긴다. 잡은 묶음의 첫 제안만 가리키므로, 사진 한 장에서 나온 다섯 건 중
     * 셋째를 수락하면 자기 id로는 잡에 닿지 못한다.
     */
    private Optional<InterpretationJob> findJob(ScheduleProposal proposal) {
        List<UUID> candidates = proposals.findGroupMembers(proposal.userId(), List.of(proposal.id())).stream()
                .map(ScheduleProposal::id)
                .toList();
        return jobs.findByUserIdAndInterpretationIdIn(proposal.userId(), candidates);
    }

    private Optional<ScheduleOrigin> originOf(InterpretationJob job) {
        if (job.sourceMessageId() == null) {
            // 공유하기에는 가리킬 메시지가 없지만 밖에서 왔다는 것은 안다. 셋을 한 덩어리로 묶어 두면
            // 방과 메시지가 없다는 이유로 아는 것까지 함께 버린다. 앱 안 입력에는 그것조차 없다 — 음성도
            // 앱 안에서 말한 것이라 여기 남길 출처가 없다.
            return InterpretationSource.of(job.inputSource()).isShare()
                    ? Optional.of(new ScheduleOrigin(InterpretationSource.SHARE, null, null, null))
                    : Optional.empty();
        }
        return receivedMessages
                .findById(job.sourceMessageId())
                .map(message -> new ScheduleOrigin(
                        job.inputSource(),
                        message.externalRoomId(),
                        channelNameOf(message),
                        message.externalMessageId()));
    }

    /**
     * 방 이름은 사용자가 고른 방에서만 온다. 제공자에게 다시 묻지 않는 이유는 수락이 외부 호출 하나를
     * 더 기다릴 이유가 없고, 이름을 못 찾아도 어느 메시지인지는 그대로 남기 때문이다.
     */
    private String channelNameOf(ReceivedMessage message) {
        return rooms.findAllByConnectionId(message.connectionId()).stream()
                .filter(room -> room.externalId().equals(message.externalRoomId()))
                .findFirst()
                .map(IntegrationRoom::name)
                .orElse(null);
    }
}
