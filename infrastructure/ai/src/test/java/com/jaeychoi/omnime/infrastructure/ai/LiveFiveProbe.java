package com.jaeychoi.omnime.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.BlockedTargetLookup;
import com.jaeychoi.omnime.domain.interpretation.ai.DetectDuplicateSchedule;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingRole;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationOrigin;
import com.jaeychoi.omnime.domain.interpretation.ai.RecentScheduleLookup;
import com.jaeychoi.omnime.domain.interpretation.ai.ResolveScheduleTarget;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleInterpretationService;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetCandidate;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetFinder;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.InMemoryCancelledScheduleArchive;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;

/**
 * <b>실제 모델을 정확히 다섯 번 부르는 실측</b>(2026-09-24, 지시문 {@code schedule-changes-2026-09-24}). 3단계 3b의 새 칸이
 * 실제 모델에서 어떻게 나오는지 입력 다섯 개를 한 번씩만 보내 모델의 답 원문과 읽어 낸 칸을 {@code build/live5.txt}에 남긴다.
 *
 * <p><b>기본으로 돌지 않는다</b>({@code -Domnime.live5=true}). 실제 AI 호출은 돈이라 사람이 허락하고 직접 돌린다 — 에이전트는
 * 이것을 돌리지 않는다. 키는 앱과 같은 환경변수({@code OPENROUTER_API_KEY}, 모델은 {@code OPENROUTER_MODEL})에서 읽는다.
 *
 * <p><b>호출 수를 못 박는다.</b> 운영 해석 경로({@link ScheduleInterpretationService})를 그대로 타되, 앞에 붙는 응답 캐시와
 * OpenAI 폴백은 뺀다 — 캐시는 같은 문장을 두 번째부터 모델 없이 끝내고, 폴백은 실패한 한 번을 두 번으로 만든다. 게이트웨이가
 * 부른 수를 세어 다섯을 넘기려 하면 부르기 전에 멈춘다. 호출이 실패하면(연결·HTTP·파싱) <b>다시 시도하지 않고</b> 오류를 적고
 * 멈춘다.
 *
 * <p>일정·임베딩·종류·최근 기록은 가짜다(달력 하나를 흉내 낸다: 매주 월요일 "주간 회의", 토요일 "치과", 5분 전에 AI가 만든
 * "치과 예약", 종류 "운동"). 재는 것은 모델의 답이고, 대상 찾기는 그 답이 서버에서 어떤 제안이 되는지 보여 주려고 붙였다.
 */
@EnabledIfSystemProperty(named = "omnime.live5", matches = "true")
class LiveFiveProbe {

    /** 보낼 입력. 순서대로 한 번씩, 모두 다섯이다. */
    private static final List<String> INPUTS = List.of(
            "주간 회의 30분 뒤로 미뤄줘", "치과를 스케일링으로 바꾸고 운동으로 옮겨줘", "방금 만든 거 3시로 바꿔줘", "이번 주 주간 회의만 취소해줘", "내일 오후 2시 강남에서 약속");

    private static final int MAX_CALLS = 5;

    /**
     * 보낼 입력 번호(1부터). {@code -Domnime.live5.only=2,3,4}(또는 {@code all})처럼 준다. 없으면 한 번도 부르지 않는다. <b>하루 호출 수가 정해져 있어</b>
     * 앞서 실패한 입력만 다시 보낼 때 이미 확인한 입력에 호출을 쓰지 않게 한다. 상한도 고른 수로 줄어든다.
     */
    private static final List<Integer> SELECTED = selected();

    private static List<Integer> selected() {
        // **고르지 않으면 부르지 않는다.** 하루 호출 수가 정해져 있는데, 번호가 테스트 JVM까지 오지 못하면(Gradle이
        // 속성을 넘기지 않으면) 다섯 모두가 불린다 — 실제로 그렇게 허락보다 두 번을 더 불렀다(2026-09-24).
        // 다섯 모두는 "all"로 적는다.
        String only = System.getProperty("omnime.live5.only", "").trim();
        if (only.isEmpty()) {
            return List.of();
        }
        if (only.equalsIgnoreCase("all")) {
            return java.util.stream.IntStream.rangeClosed(1, INPUTS.size())
                    .boxed()
                    .toList();
        }
        return java.util.Arrays.stream(only.split(","))
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .map(Integer::parseInt)
                .filter(number -> number >= 1 && number <= INPUTS.size())
                .distinct()
                .toList();
    }

    /** 고정한 "지금": 2026-09-24(목) 12:00, 서울. */
    private static final Instant NOW = Instant.parse("2026-09-24T03:00:00Z");

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final UUID USER_ID = UUID.randomUUID();

    private static final UUID WEEKLY_MEETING = UUID.randomUUID();
    private static final UUID DENTIST = UUID.randomUUID();
    private static final UUID DENTIST_BOOKED_JUST_NOW = UUID.randomUUID();
    private static final UUID EXERCISE = UUID.randomUUID();

    private static final List<ScheduleTargetCandidate> CALENDAR = List.of(
            new ScheduleTargetCandidate(
                    WEEKLY_MEETING,
                    "주간 회의",
                    null,
                    OffsetDateTime.parse("2026-09-07T10:00:00+09:00"),
                    OffsetDateTime.parse("2026-09-07T11:00:00+09:00"),
                    false,
                    InterpretationOrigin.direct(),
                    true,
                    false),
            new ScheduleTargetCandidate(
                    DENTIST,
                    "치과",
                    null,
                    OffsetDateTime.parse("2026-09-26T15:00:00+09:00"),
                    OffsetDateTime.parse("2026-09-26T16:00:00+09:00"),
                    false,
                    InterpretationOrigin.direct(),
                    false,
                    false),
            new ScheduleTargetCandidate(
                    DENTIST_BOOKED_JUST_NOW,
                    "치과 예약",
                    null,
                    OffsetDateTime.parse("2026-09-25T14:00:00+09:00"),
                    OffsetDateTime.parse("2026-09-25T15:00:00+09:00"),
                    false,
                    InterpretationOrigin.direct(),
                    false,
                    false));

    @Test
    void sendsExactlyFiveInputsOnceEach() throws Exception {
        assertThat(SELECTED)
                .as("보낼 입력을 -Domnime.live5.only=2,3 또는 all로 고른다. 고르지 않으면 한 번도 부르지 않는다")
                .isNotEmpty();
        String apiKey = System.getenv("OPENROUTER_API_KEY");
        assertThat(apiKey).as("OPENROUTER_API_KEY가 비어 있다. 부르지 않고 멈춘다").isNotBlank();
        String model = envOr("OPENROUTER_MODEL", "openai/gpt-4.1-mini");
        int maxOutputTokens = Integer.parseInt(envOr("OPENROUTER_MAX_OUTPUT_TOKENS", "512"));
        AiGateway openRouter = new OpenAiCompatibleClient(
                RestClient.builder(),
                new AiProperties.Provider(
                        "https://openrouter.ai/api/v1", apiKey, model, true, maxOutputTokens, "low", null, null),
                "OpenRouter");
        Path out = Path.of(System.getProperty("omnime.live5.out", "build/live5.txt"));
        int calls = run(openRouter, model, out, SELECTED);
        assertThat(calls).isLessThanOrEqualTo(SELECTED.size());
    }

    /**
     * 다섯 입력을 한 번씩 보내고 보고서를 {@code out}에 쓴다. 부른 수를 돌려준다. 실제 게이트웨이를 넘기는 것은
     * {@link #sendsExactlyFiveInputsOnceEach()}뿐이고, 가짜로 도는 확인은 {@code LiveFiveProbeDryRunTest}가 한다.
     */
    static int run(AiGateway provider, String model, Path out) throws java.io.IOException {
        return run(
                provider,
                model,
                out,
                java.util.stream.IntStream.rangeClosed(1, INPUTS.size()).boxed().toList());
    }

    /** {@code selection}(1부터)에 든 입력만 보낸다. 부를 수 있는 수도 그만큼이다 — 넘으면 부르기 전에 거절한다. */
    static int run(AiGateway provider, String model, Path out, List<Integer> selection) throws java.io.IOException {
        CountingGateway gateway = new CountingGateway(provider, Math.min(MAX_CALLS, selection.size()));
        ScheduleInterpretationService service = service(gateway);

        StringBuilder report = new StringBuilder();
        report.append("live5 — prompt ")
                .append(promptVersion())
                .append(", model ")
                .append(model)
                .append(", now 2026-09-24T12:00+09:00 Asia/Seoul\n");
        for (int index = 0; index < INPUTS.size(); index++) {
            if (!selection.contains(index + 1)) {
                continue;
            }
            String input = INPUTS.get(index);
            report.append("\n### ").append(index + 1).append(") ").append(input).append('\n');
            int before = gateway.calls.get();
            try {
                List<ScheduleProposal> proposals =
                        service.interpret(USER_ID, input, List.of(), null, null, null, true, true);
                report.append("raw: ").append(gateway.lastRaw).append('\n');
                proposals.forEach(proposal -> describe(proposal, report));
            } catch (NoScheduleFoundException nothing) {
                // 모델은 답했고, 그 답이 제안이 되지 못했다. 호출은 성공이라 다음으로 간다.
                report.append("raw: ").append(gateway.lastRaw).append('\n');
                report.append("result: no proposal (").append(nothing.reason()).append(")\n");
            } catch (RuntimeException failed) {
                // 다시 시도하지 않는다. 적고 멈춘다.
                report.append("raw: ").append(gateway.lastRaw).append('\n');
                report.append("ERROR (stopping, no retry): ")
                        .append(failed.getClass().getName())
                        .append(": ")
                        .append(failed.getMessage())
                        .append('\n');
                break;
            } finally {
                report.append("calls for this input: ")
                        .append(gateway.calls.get() - before)
                        .append('\n');
            }
        }
        report.append("\ntotal calls: ").append(gateway.calls.get()).append('\n');

        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.writeString(out, report.toString(), StandardCharsets.UTF_8);
        System.out.println(report);
        System.out.println("live5 written to " + out.toAbsolutePath());
        return gateway.calls.get();
    }

    private static void describe(ScheduleProposal proposal, StringBuilder report) {
        ScheduleDraft draft = proposal.proposedSchedule();
        ScheduleReference reference = proposal.targetSearch().reference();
        report.append("- type=")
                .append(proposal.type())
                .append(" confidence=")
                .append(proposal.confidence())
                .append(" reviewReason=")
                .append(proposal.reviewReason())
                .append(" status=")
                .append(proposal.status())
                .append('\n');
        if (reference != null) {
            report.append("  reference: scope=")
                    .append(reference.scope())
                    .append(" query=")
                    .append(reference.query())
                    .append(" from=")
                    .append(reference.from())
                    .append(" to=")
                    .append(reference.to())
                    .append(" location=")
                    .append(reference.location())
                    .append(" allDay=")
                    .append(reference.allDay())
                    .append(" recent=")
                    .append(reference.recent())
                    .append(" occurrenceScope=")
                    .append(reference.occurrenceScope())
                    .append('\n');
        }
        report.append("  target: ")
                .append(titlesOf(proposal.targetScheduleIds()))
                .append(" candidates=")
                .append(titlesOf(proposal.targetCandidateIds()))
                .append(" pickedBy=")
                .append(proposal.targetSearch().pickedBy())
                .append(" notFoundReason=")
                .append(proposal.targetSearch().notFoundReason())
                .append('\n');
        report.append("  draft: title=")
                .append(draft.title())
                .append(" startAt=")
                .append(draft.startAt())
                .append(" endAt=")
                .append(draft.endAt())
                .append(" date=")
                .append(draft.date())
                .append(" dateShiftDays=")
                .append(draft.dateShiftDays())
                .append(" timeOfDay=")
                .append(draft.timeOfDay())
                .append(" timeShiftMinutes=")
                .append(draft.timeShiftMinutes())
                .append(" allDay=")
                .append(draft.allDay())
                .append(" location=")
                .append(draft.location())
                .append('\n');
        report.append("        newTitle=")
                .append(draft.newTitle())
                .append(" category=")
                .append(EXERCISE.equals(draft.categoryId()) ? "운동(matched)" : draft.categoryId())
                .append(" categoryNotFound=")
                .append(draft.unmatchedCategory())
                .append(" kind=")
                .append(draft.kind())
                .append(" recurrence=")
                .append(draft.recurrence())
                .append('\n');
    }

    private static List<String> titlesOf(List<UUID> ids) {
        return ids.stream()
                .map(id -> CALENDAR.stream()
                        .filter(candidate -> candidate.scheduleId().equals(id))
                        .map(ScheduleTargetCandidate::title)
                        .findFirst()
                        .orElse(id.toString()))
                .toList();
    }

    private static ScheduleInterpretationService service(AiGateway gateway) {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        ConfirmedScheduleMutator noWrites = new ConfirmedScheduleMutator() {
            @Override
            public UUID update(ScheduleProposal proposal, UUID targetId) {
                return targetId;
            }

            @Override
            public UUID cancel(ScheduleProposal proposal, UUID targetId) {
                return targetId;
            }

            @Override
            public UUID addSteps(ScheduleProposal proposal, UUID targetId) {
                return targetId;
            }

            @Override
            public UUID editSteps(ScheduleProposal proposal, UUID targetId) {
                return targetId;
            }
        };
        return new ScheduleInterpretationService(
                gateway,
                new InMemoryScheduleProposals(),
                // 반영하지 않고 전부 카드로 남긴다. 보려는 것은 읽어 낸 칸이다.
                (userId, source, type, confidence, connectionId) ->
                        ProposalReview.requiring(ProposalReviewReason.AUTOMATION_MODE),
                (proposal, choices) -> UUID.randomUUID(),
                noWrites,
                resolver(),
                new DetectDuplicateSchedule(Duration.ofMinutes(10), (userId, reference, limit) -> List.of(), 10),
                userId -> SEOUL,
                new InMemoryScheduleStepsLookup(),
                3,
                clock,
                new InMemoryCancelledScheduleArchive(),
                new UndoWindow(Duration.ofDays(7), clock),
                (userId, name) ->
                        "운동".equals(name == null ? null : name.strip()) ? Optional.of(EXERCISE) : Optional.empty());
    }

    /** 가짜 달력 위의 실제 대상 찾기. 이름은 글자 포함으로 거르고, 임베딩은 모두 같은 벡터라 거른 것이 곧 답이다. */
    private static ResolveScheduleTarget resolver() {
        ScheduleTargetFinder finder = new ScheduleTargetFinder() {
            @Override
            public List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit) {
                return CALENDAR.stream()
                        .filter(candidate -> named(candidate, reference.query()))
                        .filter(candidate -> within(candidate, reference))
                        .toList();
            }

            @Override
            public List<ScheduleTargetCandidate> findCandidatesByIds(
                    UUID userId, ScheduleReference reference, List<UUID> scheduleIds) {
                List<ScheduleTargetCandidate> found = new ArrayList<>();
                scheduleIds.forEach(id -> CALENDAR.stream()
                        .filter(candidate -> candidate.scheduleId().equals(id))
                        .forEach(found::add));
                return found;
            }
        };
        EmbeddingGateway sameVector = new EmbeddingGateway() {
            @Override
            public String model() {
                return "same-vector";
            }

            @Override
            public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
                return texts.stream().map(text -> List.of(1f, 0f)).toList();
            }
        };
        RecentScheduleLookup recent = new RecentScheduleLookup() {
            @Override
            public List<UUID> appliedByAiSince(UUID userId, InterpretationOrigin origin, OffsetDateTime since) {
                return List.of(DENTIST_BOOKED_JUST_NOW);
            }

            @Override
            public List<UUID> changedSince(UUID userId, OffsetDateTime since) {
                return List.of(DENTIST_BOOKED_JUST_NOW, DENTIST);
            }
        };
        return new ResolveScheduleTarget(
                finder,
                sameVector,
                Duration.ofDays(7),
                0.6,
                0.7,
                0.1,
                20,
                5,
                5,
                0.35,
                3,
                3,
                0.1,
                BlockedTargetLookup.NONE,
                0.88,
                0,
                0,
                recent,
                Duration.ofMinutes(30),
                Duration.ofDays(1));
    }

    private static boolean named(ScheduleTargetCandidate candidate, String query) {
        if (query == null) {
            return true;
        }
        String title = candidate.title().replace(" ", "");
        String said = query.replace(" ", "");
        return title.equals(said) || (said.length() >= 2 && title.contains(said));
    }

    /** 기간을 말했으면 그 안에 있는 것만. 반복 계열은 기간과 무관하게 살린다(운영 조회와 같다). */
    private static boolean within(ScheduleTargetCandidate candidate, ScheduleReference reference) {
        if (candidate.recurring() || !reference.hasRange()) {
            return true;
        }
        OffsetDateTime start = candidate.startAt();
        return (reference.to() == null || start.isBefore(reference.to()))
                && (reference.from() == null || !start.isBefore(reference.from()));
    }

    private static String envOr(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    /** 이 실측이 쓰는 지시문 이름. 운영 제안에 남는 이름과 같다. */
    private static String promptVersion() {
        return com.jaeychoi.omnime.domain.interpretation.ai.PromptVersionBridge.version();
    }

    /** 부른 수를 세고, 다섯을 넘기려 하면 부르기 전에 멈춘다. 모델의 답 원문을 붙잡아 둔다. */
    private static final class CountingGateway implements AiGateway {

        private final AiGateway delegate;
        private final AtomicInteger calls = new AtomicInteger();
        private String lastRaw = "(no response)";

        private final int limit;

        private CountingGateway(AiGateway delegate, int limit) {
            this.delegate = delegate;
            this.limit = limit;
        }

        @Override
        public AiResponse generate(AiRequest request) {
            if (calls.incrementAndGet() > limit) {
                throw new IllegalStateException("live5 would exceed " + limit + " calls; refusing to call");
            }
            lastRaw = "(no response)";
            AiResponse response = delegate.generate(request);
            lastRaw = response.content() + "   [model " + response.model() + "]";
            return response;
        }
    }
}
