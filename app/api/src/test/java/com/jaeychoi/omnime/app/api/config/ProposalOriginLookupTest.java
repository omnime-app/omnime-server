package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessage;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.interpretation.job.InMemoryInterpretationJobs;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.RoomOrigin;
import com.jaeychoi.omnime.domain.interpretation.job.RoomPost;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;

/**
 * 수락한 제안이 어느 방의 어느 메시지에서 나왔는지. 방 묶음 요청은 연동·방을 잡이 들고, 가리키는 메시지는 묶음의 마지막 말이다.
 */
class ProposalOriginLookupTest {

    private static final Instant NOW = Instant.parse("2026-09-28T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID CONNECTION_ID = UUID.randomUUID();

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final IntegrationFixture.InMemoryReceivedMessages received =
            new IntegrationFixture.InMemoryReceivedMessages();
    private final IntegrationFixture.InMemoryRooms rooms = new IntegrationFixture.InMemoryRooms();
    private final ProposalOriginLookup lookup = new ProposalOriginLookup(jobs, proposals, received, rooms);

    @Test
    void pointsAtTheRoomOfTheBundleAndItsLastMessage() {
        rooms.replaceAll(CONNECTION_ID, List.of(new IntegrationRoom("C1", "회식 채널")));
        UUID first = receive("1700000000.000100");
        UUID last = receive("1700000060.000200");
        ScheduleProposal proposal = proposals.save(proposal());
        InterpretationJob job = jobs.save(InterpretationJob.fromRoom(
                USER_ID,
                "slack",
                new RoomOrigin(CONNECTION_ID, "C1", UUID.randomUUID(), null),
                List.of(
                        InterpretationMessage.posted("금요일?", NOW, new RoomPost(first, "A")),
                        InterpretationMessage.posted("ㅇㅋ 금요일 7시", NOW.plusSeconds(60), new RoomPost(last, "B"))),
                NOW));
        jobs.claim(job.id(), NOW);
        jobs.finishDone(job.id(), proposal.id(), NOW);

        assertThat(lookup.of(proposal)).isEqualTo(new ScheduleOrigin("slack", "C1", "회식 채널", "1700000060.000200"));
    }

    @Test
    void givesTheRequestIdOnlyToWhoeverSentIt() {
        ScheduleProposal proposal = proposals.save(proposal());
        InterpretationJob job = jobs.save(InterpretationJob.fromRoom(
                USER_ID,
                "slack",
                new RoomOrigin(CONNECTION_ID, "C1", UUID.randomUUID(), null),
                List.of(InterpretationMessage.posted(
                        "ㅇㅋ 금요일 7시", NOW, new RoomPost(receive("1700000000.000300"), "A"))),
                NOW));
        jobs.claim(job.id(), NOW);
        jobs.finishDone(job.id(), proposal.id(), NOW);

        assertThat(lookup.ownRequestIdsByProposal(USER_ID, List.of(proposal))).containsEntry(proposal.id(), job.id());
        assertThat(lookup.ownRequestIdsByProposal(UUID.randomUUID(), List.of(proposal)))
                .isEmpty();
    }

    private UUID receive(String externalMessageId) {
        ReceivedMessage message =
                new ReceivedMessage(UUID.randomUUID(), CONNECTION_ID, "C1", externalMessageId, "본문", 0.4f, NOW, NOW);
        received.saveIfAbsent(message);
        return message.id();
    }

    private static ScheduleProposal proposal() {
        return ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                List.of(),
                List.of(),
                ProposalReviewReason.AUTOMATION_MODE,
                0.9,
                false,
                "금요일 7시 회식",
                List.of(),
                new ScheduleDraft(
                        "회식",
                        OffsetDateTime.parse("2026-10-02T19:00+09:00"),
                        null,
                        null,
                        null,
                        OffsetDateTime.parse("2026-10-02T21:00+09:00"),
                        false,
                        null,
                        null,
                        null,
                        DraftCategoryKind.PLAIN,
                        DraftRecurrence.NONE,
                        null,
                        null,
                        null),
                InterpretationTrace.unknown());
    }
}
