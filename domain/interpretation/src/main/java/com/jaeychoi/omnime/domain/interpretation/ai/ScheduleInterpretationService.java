package com.jaeychoi.omnime.domain.interpretation.ai;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.earlier.CreatedScheduleLookup;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierConversation;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierItem;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierItemKind;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.AskedTeamSettings;
import com.jaeychoi.omnime.domain.interpretation.proposal.CategoryNameLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.ChangeUnclearReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalTeam;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleAcceptChoices;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.SoleCategoryLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepLine;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepRename;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetChangeCheck;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetNotFoundReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourses;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledSchedule;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledScheduleArchive;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoRecord;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;
import com.jaeychoi.omnime.domain.interpretation.view.AnswerCalendarView;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewAnswer;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.RequiredArgsConstructor;

/**
 * 입력을 해석해 AI 제안으로 남긴다. 결과를 그때그때 버리지 않고 저장하므로 AI Inbox가 나중에 다시
 * 열어볼 수 있다.
 *
 * <p><b>한 입력에서 제안이 여러 건 나올 수 있다.</b> 시간표 사진 한 장이나 단톡 공지 한 줄에 일정이
 * 다섯 개 들어 있으면 예전에는 한 건만 남고 넷은 아무 신호 없이 사라졌다. 같은 입력에서 나온 제안들은
 * 묶음 id를 공유해 함께 보여줄 수 있다 — 한 건뿐이면 묶을 것이 없으므로 묶음 id는 비어 있다.
 *
 * <p><b>신뢰도는 제안마다 따로 매긴다.</b> 다섯 건 중 둘은 확실하고 셋은 흐릿할 수 있다. 자동화 판정을
 * 해석 전체에 한 번만 걸면 흐릿한 셋이 확실한 둘에 묻어 확정되거나, 확실한 둘이 흐릿한 셋 때문에
 * 붙잡힌다.
 *
 * <p>지시문은 요청마다 새로 만든다({@link ScheduleReader}). 사용자의 시간대에서 본 "지금"이 들어가야
 * 상대 날짜가 풀리기 때문이다 — 상수 하나로 고정할 수 없다.
 *
 * <p>자동 확정 여부는 사용자의 자동화 설정({@link ProposalReviewPolicy})이 정한다. 신뢰도가 사용자의
 * 최소 신뢰도에 못 미치면 자동 모드여도 확인 대상으로 남는다.
 *
 * <p>제안이 되지 못하는 결과는 걸러 낸다. <b>기준은 조치마다 다르다</b> — 생성은 시작 시각이 있어야
 * 하고, 변경은 바꿀 것이 하나는 있어야 하며, 취소는 대상을 가리킬 수만 있으면 된다. 여러 건 중 일부가
 * 걸리면 그것만 버리고, 하나도 남지 않으면 {@link NoScheduleFoundException}으로 끝난다. 확인할 수
 * 없는 반쪽짜리 제안을 인박스에 쌓지 않는다.
 *
 * <p>모델이 실제로 돌려준 본문은 제안과 함께 저장한다({@link InterpretationTrace}). 이 경로에서 나온
 * 오독은 재시도되지 않아서, 기록이 없으면 다시는 볼 수 없다.
 *
 * <p><b>무엇을 보고 만든 제안인지도 함께 남긴다.</b> 텍스트는 {@code originalMessage}로 남고 있었지만
 * 이미지는 아무 데도 남지 않아, 사진으로 만든 일정에서 그 사진으로 되돌아갈 방법이 없었다. 들어온
 * {@link InterpretationImage}의 자산 id를 제안마다 붙인다.
 *
 * <p><b>달력에 물은 말("10월 6일 일정 뭐 있어?")에도 답한다.</b> 모델은 찾기 조건만 만들고 일정은 서버가 달력에서 찾는다
 * ({@link AnswerCalendarView}). 보기만 물은 요청은 제안 없이 답이고({@link InterpretationAnswer}), 추가·변경을 섞어 말하면 둘 다 낸다.
 *
 * <p><b>대화의 앞 턴(EARLIER) 번호를 푼다.</b> "2번 11시로", "아니 4시로"의 번호는 모델이 본 번호 표({@link EarlierConversation})로
 * 푼다 — 일정이면 그 일정 하나로 못 박고(고칠 수 있는지는 대상 찾기가 본다), 대기 중인 새 일정 제안이면 찾을 일정이 없으니 <b>초안을
 * 고친 새 제안</b>을 내고 옛 제안을 {@link ProposalStatus#CORRECTED}로 둔다. 풀 수 없는 번호는 버리고 함께 온 이름·때로, 그것도
 * 없으면 "최근 일정"으로 찾는다. 번호로 정한 대상과 고친 제안은 자동으로 반영하지 않는다 — 운영에서 아직 재 보지 않은 길이다
 * (3단계 새 칸과 같은 결정).
 *
 * <p><b>대기 중인 새 일정 카드를 번호로 가리킨 취소("그거 넣지 마")는 그 카드를 닫는다.</b> 찾을 일정이 아직 없으니 취소 제안을 내면
 * "찾지 못했어요"로 끝난다 — 사용자가 카드의 "무시"를 누른 것과 같게 닫고 묻지 않는다(2026-09-28 결정). 닫는 일은 요청 id를 아는 잡이
 * 하므로 여기서는 답({@link InterpretationAnswer#dismissals()})에 싣기만 한다. 닫기만 한 요청도 빈손이 아니다.
 *
 * <p><b>있는 여정의 코스를 고치는 말("강릉 여행 둘째 날 3시에 경포대 추가", "초당 순두부 빼줘")은 따로 간다</b>
 * ({@link #proposeCourseEdit}) — 여정만 찾고, 코스에서 곳을 맞추고, 언제나 묻는다(2026-09-29 결정 D8·D10·D11·D12). 대기 중인 새 여정을
 * 번호로 가리켰으면 그 초안의 코스를 고친 새 제안이다.
 */
@RequiredArgsConstructor
public class ScheduleInterpretationService {

    /** 입력을 AI에게 읽힌다. 지시문 하나로 읽을지, 나눠 읽을지는 이 구현이 정한다. */
    private final ScheduleReader reader;

    private final ScheduleProposalRepository proposals;
    private final ProposalReviewPolicy reviewPolicy;
    private final ConfirmedScheduleCreator schedules;
    private final ConfirmedScheduleMutator mutations;
    private final ResolveScheduleTarget targets;
    private final DetectDuplicateSchedule duplicates;
    private final UserTimezoneResolver timezones;
    private final ScheduleStepsLookup stepsLookup;

    /**
     * 한 입력에서 뽑을 제안 수의 상한. 상수가 아니라 설정에서 오는 이유는 이 값이 나중에 무료/유료
     * 경계가 되기 때문이다 — 배포 없이 움직일 수 있어야 한다.
     *
     * <p>TODO(BM): 상한과 모델, 이미지 해상도는 앞으로 사용자 요금제에 따라 달라진다. 지금은 셋 다
     * 전역 설정값 하나이고, 요금제 자체가 아직 없으므로 여기서 등급을 구현하지 않는다.
     */
    private final int maxEvents;

    private final Clock clock;
    /** 자동으로 반영한 취소도 되돌릴 수 있게 지우기 직전의 사본을 남긴다. */
    private final CancelledScheduleArchive cancelledSchedules;

    private final UndoWindow undoWindow;
    /** 변경이 말한 종류 이름을 사용자의 종류로 맞춘다(3-3). */
    private final CategoryNameLookup categoryNames;

    /** 달력에 물은 말의 답을 찾는다. */
    private final AnswerCalendarView calendarView;

    /** 앞 턴 번호가 가리킨 새 일정 제안이 그사이 수락됐으면 만든 일정으로 푼다. */
    private final CreatedScheduleLookup createdSchedules;

    /** 새 일정을 자동으로 넣을 때의 종류 — 그 성격의 종류가 꼭 하나일 때만 있다. */
    private final SoleCategoryLookup soleCategories;

    /** 코스 고치기가 가리키는 여정과 그 코스. */
    private final ItineraryCourses courses;

    /** 정해진 대상에서 변경이 애매한지(2026-09-29 결정) — 대상의 모양은 일정 도메인이 안다. */
    private final TargetChangeCheck changeCheck;

    /** 모임 연동에서 온 요청의 중복은 그 모임의 모임 일정과 견준다(2026-10-05). */
    private final TeamDuplicateLookup teamDuplicates;

    /** AI 대화에서 고른 모임의 멤버 — 모임 조각에 이름을 주고, 읽은 이름을 사람에 맞춘다. */
    private final AskedTeamMembers askedTeamMembers;

    /** 대화의 글이 나에게 온 참여 요청에 대한 답인가 — 답이면 만들기·고치기 길로 가지 않고 답 카드가 된다. */
    private final InviteReplies inviteReplies;

    /** 모임 일정을 모르는 조립(시험). 모임 제안의 중복은 없다. */
    public ScheduleInterpretationService(
            ScheduleReader reader,
            ScheduleProposalRepository proposals,
            ProposalReviewPolicy reviewPolicy,
            ConfirmedScheduleCreator schedules,
            ConfirmedScheduleMutator mutations,
            ResolveScheduleTarget targets,
            DetectDuplicateSchedule duplicates,
            UserTimezoneResolver timezones,
            ScheduleStepsLookup stepsLookup,
            int maxEvents,
            Clock clock,
            CancelledScheduleArchive cancelledSchedules,
            UndoWindow undoWindow,
            CategoryNameLookup categoryNames,
            AnswerCalendarView calendarView,
            CreatedScheduleLookup createdSchedules,
            SoleCategoryLookup soleCategories,
            ItineraryCourses courses,
            TargetChangeCheck changeCheck) {
        this(
                reader,
                proposals,
                reviewPolicy,
                schedules,
                mutations,
                targets,
                duplicates,
                timezones,
                stepsLookup,
                maxEvents,
                clock,
                cancelledSchedules,
                undoWindow,
                categoryNames,
                calendarView,
                createdSchedules,
                soleCategories,
                courses,
                changeCheck,
                TeamDuplicateLookup.NONE,
                AskedTeamMembers.NONE,
                InviteReplies.NONE);
    }

    /** 변경의 애매함을 보지 않는 조립(시험). */
    public ScheduleInterpretationService(
            ScheduleReader reader,
            ScheduleProposalRepository proposals,
            ProposalReviewPolicy reviewPolicy,
            ConfirmedScheduleCreator schedules,
            ConfirmedScheduleMutator mutations,
            ResolveScheduleTarget targets,
            DetectDuplicateSchedule duplicates,
            UserTimezoneResolver timezones,
            ScheduleStepsLookup stepsLookup,
            int maxEvents,
            Clock clock,
            CancelledScheduleArchive cancelledSchedules,
            UndoWindow undoWindow,
            CategoryNameLookup categoryNames,
            AnswerCalendarView calendarView,
            CreatedScheduleLookup createdSchedules,
            SoleCategoryLookup soleCategories,
            ItineraryCourses courses) {
        this(
                reader,
                proposals,
                reviewPolicy,
                schedules,
                mutations,
                targets,
                duplicates,
                timezones,
                stepsLookup,
                maxEvents,
                clock,
                cancelledSchedules,
                undoWindow,
                categoryNames,
                calendarView,
                createdSchedules,
                soleCategories,
                courses,
                TargetChangeCheck.NONE);
    }

    /** 코스를 모르는 조립(시험). 코스 고치기는 대상 여정을 찾지 못한다. */
    public ScheduleInterpretationService(
            ScheduleReader reader,
            ScheduleProposalRepository proposals,
            ProposalReviewPolicy reviewPolicy,
            ConfirmedScheduleCreator schedules,
            ConfirmedScheduleMutator mutations,
            ResolveScheduleTarget targets,
            DetectDuplicateSchedule duplicates,
            UserTimezoneResolver timezones,
            ScheduleStepsLookup stepsLookup,
            int maxEvents,
            Clock clock,
            CancelledScheduleArchive cancelledSchedules,
            UndoWindow undoWindow,
            CategoryNameLookup categoryNames,
            AnswerCalendarView calendarView,
            CreatedScheduleLookup createdSchedules,
            SoleCategoryLookup soleCategories) {
        this(
                reader,
                proposals,
                reviewPolicy,
                schedules,
                mutations,
                targets,
                duplicates,
                timezones,
                stepsLookup,
                maxEvents,
                clock,
                cancelledSchedules,
                undoWindow,
                categoryNames,
                calendarView,
                createdSchedules,
                soleCategories,
                ItineraryCourses.NONE);
    }

    // ADJUST_DATES_TO_CONTEXT_TIME_ZONE이 기본으로 켜져 있어, 그냥 두면 모델이 +09:00으로 준 시각을
    // 매퍼의 기본 시간대(UTC)로 옮겨 Z로 만든다. 순간은 같지만 오프셋이 사라져서 서울 09:00이
    // 사용자에게 전날 자정으로 보인다. 지시문으로 오프셋을 못 박아 놓고 파서가 지우면 소용없다.
    private final ObjectMapper objectMapper = new ObjectMapper()
            .findAndRegisterModules()
            .disable(DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE);

    /**
     * 요청 하나를 해석한다. 받는 것은 이렇다.
     *
     * <ul>
     *   <li>{@code messages} — 보낸 말. <b>보낸 차례</b>이고, 말마다 제 메모와 보낸 때를 든다. 모델에게는 말마다 그 메모가
     *       적은 차례로 먼저(기준은 저마다 적은 때), 보낸 글이 그다음(기준은 그 말을 보낸 때)으로 이어진다 — 대화를 읽듯 시간
     *       순서로 읽힌다. 9월 20일에 적은 메모의 "내일"은 9월 21일이고, 자정을 넘겨 이어 보낸 "내일"은 그다음 날이다.
     *       <b>말한 때는 부르는 쪽이 정한다</b> — 메신저 메시지는 방에 올라온 때, 사용자가 보낸 말은 보낸 때다. 대상 찾기(기간·
     *       지난 일정 감점)는 여전히 지금을 본다 — 말한 때 기준으로 푼 날짜와 달력의 지금은 다른 물음이다.
     *   <li>{@code images} — 요청이 올린 사진 전부. 말의 차례대로다.
     *   <li>{@code source} — 어디서 왔는지. 메신저에서 온 메시지는 같은 텍스트라도 자동화 설정이 다르므로, 무엇을 넣었는지
     *       (모달리티)와 어디서 왔는지를 갈라서 받는다. 비어 있으면 직접 입력으로 보고 모달리티(이미지 유무)에서 유도한다.
     *   <li>{@code room}·{@code connectionId} — 어느 <b>연동의 어느 방</b>에서 왔는지. 연동 메시지에서만 채워진다. 방은 대상
     *       판정을 좁히고, 연동에서 온 것은 언제나 확인으로 올린다. 출처와 갈라
     *       받는 이유는 잡에 적혀 있는 출처와 달리 둘은 받아 둔 메시지를 되짚어야 나오고, 그 조회는 이 모듈이 할 수 없어서다.
     *   <li>{@code acceptsStepEdits} — 하위 작업을 고치는 제안까지 받는지. <b>그 제안을 그릴 줄 아는 앱이 직접 보낸
     *       입력</b>에서만 참이다 — 옛 앱은 모르는 제안 종류를 빈 새 일정으로 읽고 목록에서 조용히 빼서, 제안이 영원히 대기로
     *       남는다. 메신저에서 흘러든 말이 내 하위 작업을 고치는 것도 막는다.
     *   <li>{@code acceptsRenames} — 변경 제안의 새 칸(분 이동·새 제목·종류)까지 받는지. 거짓이면 세 칸을 빼고, 남는 것이
     *       없으면 그 건은 제안이 되지 않는다.
     * </ul>
     *
     * <p>다시 보내며 덧붙인 한 줄({@link UserCorrection}의 표식이 붙은 글)은 말에서 갈라 지시문의 HINT 란으로 올린다. 본문에
     * 섞인 채로는 교정으로 읽히지 않는다.
     *
     * <p>메신저 방 묶음이면 말마다 말한 사람의 가명({@link SentMessage#speaker()})이 붙고, {@code previous}에 묶음 앞의 말이 온다 —
     * 앞 묶음에서 이미 읽었거나 관문에서 떨어진 말이라 문맥으로만 읽힌다.
     *
     * @param earlier 대화의 앞 턴. 대화 요청이 아니거나 앞 턴이 없으면 {@link EarlierConversation#none()}
     * @param previous 방 묶음 앞의 말. 방 묶음이 아니거나 문맥이 없으면 비어 있다
     */
    public InterpretationAnswer interpret(
            UUID userId,
            List<SentMessage> messages,
            List<InterpretationImage> images,
            InterpretationSource source,
            String room,
            UUID connectionId,
            boolean acceptsStepEdits,
            boolean acceptsRenames,
            EarlierConversation earlier,
            List<SentMessage> previous) {
        return interpret(
                userId,
                messages,
                images,
                source,
                room,
                connectionId,
                acceptsStepEdits,
                acceptsRenames,
                earlier,
                previous,
                null);
    }

    /**
     * 모임 연동에서 온 요청까지 받는 해석. {@code team}이 있으면 제안은 그 모임의 것이 된다({@link TeamRoute}) — 새 일정만 남기고,
     * 종류를 고르지 않고, <b>언제나 "AI가 찾은 일정"으로 올린다</b>. 모임 일정을 저절로 만들지 않는다 — 멤버가 확인 시트에서 종류와
     * 함께할 멤버를 골라 만든다(2026-10-05 사용자 결정).
     *
     * @param team 모임 연동에서 왔으면 그 모임과 출처. 개인 요청이면 비어 있다
     */
    public InterpretationAnswer interpret(
            UUID userId,
            List<SentMessage> messages,
            List<InterpretationImage> images,
            InterpretationSource source,
            String room,
            UUID connectionId,
            boolean acceptsStepEdits,
            boolean acceptsRenames,
            EarlierConversation earlier,
            List<SentMessage> previous,
            TeamRoute team) {
        return interpret(
                userId,
                messages,
                images,
                source,
                room,
                connectionId,
                acceptsStepEdits,
                acceptsRenames,
                earlier,
                previous,
                team,
                AskedTeams.none());
    }

    /**
     * AI 대화에서 {@code @}으로 모임을 고른 요청까지 받는 해석. 새 일정은 고른 모임마다 제안 하나가 되고({@link AskedTeams}), 요청한
     * 사람만 본다. 모임 연동의 방에서 온 요청({@code team})이면 고른 모임은 없다.
     *
     * @param asked AI 대화에서 고른 모임. 고르지 않았으면 {@link AskedTeams#none()}
     */
    public InterpretationAnswer interpret(
            UUID userId,
            List<SentMessage> messages,
            List<InterpretationImage> images,
            InterpretationSource source,
            String room,
            UUID connectionId,
            boolean acceptsStepEdits,
            boolean acceptsRenames,
            EarlierConversation earlier,
            List<SentMessage> previous,
            TeamRoute team,
            AskedTeams asked) {
        List<InterpretationImage> inputImages = images == null ? List.of() : images;
        // 같은 "지금"을 지시문과 대상 찾기가 함께 쓴다. 따로 읽으면 자정 근처에서 모델이 푼 "오늘"과
        // 서버가 재는 "오늘"이 하루 어긋난다.
        ZonedDateTime now = clock.instant().atZone(timezones.timezoneOf(userId));
        List<ScheduleReader.Message> said = new ArrayList<>();
        List<String> original = new ArrayList<>();
        String hint = null;
        // 사진의 기준 시각은 마지막 말을 보낸 때다. 말이 하나면 그 말을 보낸 때이고, 그것이 지금까지의 모양이다.
        ZonedDateTime lastSaid = now;
        for (SentMessage message : messages) {
            ZonedDateTime sentAt = referenceOf(message.sentAt(), now);
            lastSaid = sentAt;
            List<WrittenNote> memos = message.memos().stream()
                    .filter(memo -> memo.text() != null && !memo.text().isBlank())
                    .toList();
            memos.forEach(
                    memo -> said.add(ScheduleReader.Message.written(memo.text(), referenceOf(memo.writtenAt(), now))));
            UserCorrection.Split split = UserCorrection.split(message.text());
            if (split.input() != null && !split.input().isBlank()) {
                said.add(
                        message.speaker() == null
                                ? ScheduleReader.Message.sent(split.input(), sentAt)
                                : ScheduleReader.Message.posted(split.input(), message.speaker(), sentAt));
            }
            // 덧붙인 한 줄은 뒤의 것이 앞선다. 재시도는 한 번뿐이라 지금은 많아야 하나다.
            hint = split.hint() != null ? split.hint() : hint;
            String part = originalMessageOf(memos, message.text());
            if (part != null && !part.isBlank()) {
                original.add(part);
            }
        }
        if (said.isEmpty() && hint == null && inputImages.isEmpty()) {
            throw new InterpretationInputRequiredException();
        }

        List<URI> imageUrls = inputImages.stream().map(InterpretationImage::url).toList();
        // 사용자가 보낸 출처가 아니면 메신저에서 저절로 읽은 것이다. 사용량 장부가 그 몫을 가른다.
        boolean automatic =
                source != null && !InterpretationSource.userSubmittedValues().contains(source.value());
        List<ScheduleReader.Message> before = previous == null
                ? List.of()
                : previous.stream()
                        .filter(post -> post.text() != null && !post.text().isBlank())
                        .map(post -> ScheduleReader.Message.posted(
                                post.text(), post.speaker(), referenceOf(post.sentAt(), now)))
                        .toList();
        // 참여 답 — 대화에서 쓴 글이고 나에게 열린 참여 요청이 있으면 따로 먼저 묻는다. 메신저 방·모임 연동·사진·고쳐 달라는 한 줄은
        // 아니다(그 글은 남의 요청에 답할 사람이 쓴 것이 아니거나, 앞 해석을 고치는 것이다).
        if (room == null && team == null && inputImages.isEmpty() && hint == null && !automatic && !said.isEmpty()) {
            String text = said.stream().map(ScheduleReader.Message::text).collect(Collectors.joining("\n"));
            Optional<InviteReplies.Reply> reply = inviteReplies.read(userId, text, lastSaid, automatic);
            if (reply.isPresent()) {
                return new InterpretationAnswer(
                        answerCards(userId, reply.get(), original.isEmpty() ? null : String.join("\n", original)),
                        null,
                        List.of());
            }
        }
        AskedTeams askedTeams = asked == null ? AskedTeams.none() : asked;
        Map<UUID, List<AskedTeamMembers.Member>> askedMembers = membersOf(userId, askedTeams);
        ScheduleReader.Reading reading = reader.read(new ScheduleReader.Input(
                userId,
                lastSaid,
                said,
                hint,
                imageUrls,
                automatic,
                earlier.block(),
                before,
                earlier.pickedNumbers(),
                memberNames(askedMembers),
                askedTeams.asked() && !askedTeams.available().isEmpty()));
        InterpretedSchedules interpreted = parse(reading.json());
        // 원문은 읽은 말 전부다. 메모만 보낸 요청의 제안이 빈 원문을 들면 무엇을 보고 만들었는지 되짚을 수 없다.
        Proposing proposing = new Proposing(
                userId,
                now,
                source,
                inputImages,
                room,
                connectionId,
                acceptsStepEdits,
                acceptsRenames,
                original.isEmpty() ? null : String.join("\n", original),
                null,
                earlier,
                team,
                askedTeams,
                askedMembers);
        if (interpreted.view() == null) {
            Proposed proposed = propose(proposing, reading, interpreted);
            return new InterpretationAnswer(proposed.proposals(), null, proposed.dismissals());
        }
        Proposed proposed = proposeBesideView(proposing, reading, interpreted);
        // 제안을 먼저 남긴다. "회의 추가하고 내일 일정 보여줘"면 자동으로 반영된 회의도 답에 든다.
        CalendarViewAnswer view = calendarView.answer(userId, interpreted.view(), now);
        return new InterpretationAnswer(proposed.proposals(), view, proposed.dismissals());
    }

    /**
     * 달력에도 물은 요청의 제안. <b>보기의 답이 있으면 제안이 하나도 없어도 빈손이 아니다</b> — 섞어 말한 추가·변경이 제안이 되지
     * 못했으면(시각을 풀지 못함, 바꿀 것이 없음) 그 몫만 없고 답은 보기로 선다.
     */
    private Proposed proposeBesideView(
            Proposing proposing, ScheduleReader.Reading reading, InterpretedSchedules interpreted) {
        if (interpreted.events().isEmpty()) {
            return Proposed.NOTHING;
        }
        try {
            return propose(proposing, reading, interpreted);
        } catch (NoScheduleFoundException nothingProposed) {
            return Proposed.NOTHING;
        }
    }

    /**
     * 일정 하나를 <b>분석한</b> 답을 제안으로 남긴다. 답은 해석과 같은 모양({@code {"events":[...]}})이라 뒤쪽 — 초안, 종류
     * 맞추기, 하위 작업 자리 재기, 서버 규칙 — 을 그대로 지난다. 다른 것은 셋이다.
     *
     * <ul>
     *   <li><b>대상을 찾지 않는다.</b> 변경·하위 작업은 분석한 일정 하나로 못 박는다({@link ScheduleReference#fixed}). 모델이
     *       적은 조건은 버린다. 그 일정을 이 사람이 고칠 수 있는지는 대상 찾기가 확인한다
     *   <li><b>언제나 확인을 받는다.</b> 사용자가 눌러 부른 것이라 이미 의사를 지났고, 나오는 것은 "이렇게 해 볼까요"다 —
     *       자동 모드여도 반영하지 않는다
     *   <li>하위 작업 고치기와 새 칸을 받는다. 분석은 그것을 그리는 새 앱만 부른다
     * </ul>
     *
     * @param notes 분석한 메모(제안의 원문으로 남는다). 비어 있을 수 있다
     */
    public List<ScheduleProposal> proposeAnalysis(
            UUID userId, UUID scheduleId, String notes, ScheduleReader.Reading reading) {
        // 분석은 달력에 묻지 않는다 — 분석 지시문의 답에는 보기가 없다. 앞 턴이 없으니 닫을 카드도 없다.
        return propose(
                        new Proposing(
                                userId,
                                clock.instant().atZone(timezones.timezoneOf(userId)),
                                null,
                                List.of(),
                                null,
                                null,
                                true,
                                true,
                                notes,
                                scheduleId,
                                EarlierConversation.none(),
                                null,
                                AskedTeams.none(),
                                Map.of()),
                        reading,
                        parse(reading.json()))
                .proposals();
    }

    /**
     * 에이전트의 제안 도구가 낸 일 하나를 제안으로 만든다. 해석 길과 <b>같은 규칙</b>을 지난다 — 중복 의심, 확인 사유, 조치별 신뢰도
     * 하한과 자동화 설정, 하위 작업·코스, 종류 이름 맞추기, 자동 반영과 되돌리기 재료.
     *
     * <p>다른 점은 하나다. <b>대상을 찾지 않는다.</b> 모델이 도구로 일정을 보고 골랐고, 도구가 참조를 풀어 권한까지 확인한 id가
     * 온다. 그 일정을 이 사람이 고칠 수 있는지는 대상 확인이 한 번 더 본다. 정해 둔 대상이라 바꾸기·취소는 언제나 확인을 받는다.
     *
     * @param originalMessage 사용자가 한 말(제안의 원문으로 남는다)
     * @param promptVersion 어느 에이전트·지시문 판이 낸 것인지 — 제안의 근거로 남는다
     * @throws NoScheduleFoundException 제안이 성립하지 않으면(시각을 못 풀었음, 바꿀 것이 없음, 대상이 없음) 그 까닭과 함께
     */
    public List<ScheduleProposal> proposeForAgent(
            UUID userId,
            InterpretationSource source,
            UUID connectionId,
            String originalMessage,
            AgentPlannedEvent planned,
            String promptVersion,
            String model) {
        return proposeForAgent(
                userId, source, connectionId, originalMessage, planned, promptVersion, model, AskedTeams.none());
    }

    /**
     * 모임 일정까지 받는 에이전트 제안. 새 일정은 {@code asked}의 모임마다 모임 일정 제안이 된다 — {@code @}모임 요청과 같은 규칙(멤버
     * 맞추기·설정·[보내기])이다. {@code asked}는 부르는 쪽이 이 사람이 지금 모임 일정을 만들 수 있는 모임으로 걸러 둔 것이다.
     */
    public List<ScheduleProposal> proposeForAgent(
            UUID userId,
            InterpretationSource source,
            UUID connectionId,
            String originalMessage,
            AgentPlannedEvent planned,
            String promptVersion,
            String model,
            AskedTeams asked) {
        return proposeForAgent(
                userId, source, connectionId, originalMessage, planned, promptVersion, model, asked, null);
    }

    /**
     * 모임 연동 방의 묶음에서 에이전트가 낸 일. {@code team}이 있으면 해석 길의 모임 연동과 같다 — 새 일정만 그 모임의 함께 보는 제안이
     * 되고, 바꾸기·취소는 올리지 않는다. {@code team}은 부르는 쪽이 작업 행의 방에서 만든 것이다.
     */
    public List<ScheduleProposal> proposeForAgent(
            UUID userId,
            InterpretationSource source,
            UUID connectionId,
            String originalMessage,
            AgentPlannedEvent planned,
            String promptVersion,
            String model,
            AskedTeams asked,
            TeamRoute team) {
        InterpretedSchedule event;
        try {
            event = objectMapper.treeToValue(planned.event(), InterpretedSchedule.class);
        } catch (JsonProcessingException wrongShape) {
            throw new NoScheduleFoundException(InterpretationFailureReason.TIME_UNRESOLVED);
        }
        ZonedDateTime now = clock.instant().atZone(timezones.timezoneOf(userId));
        if (planned.target().isPresent()) {
            event = event.pinnedTo(planned.referenceTo(planned.target().get()));
            // 모델이 고른 일정을 이 사람이 고칠 수 없으면(보기만·지움·가져온 일정) 제안을 만들지 않는다. 해석 길은 여기서
            // "찾지 못했어요, 골라 주세요" 카드를 남기지만, 에이전트는 이미 보고 골랐다 — 까닭을 돌려받아 말로 알린다.
            ScheduleTargetResolution checked = targets.resolve(
                    userId,
                    event.type(),
                    event.targetReference(),
                    now.toOffsetDateTime(),
                    InterpretationOrigin.of(source == null ? null : source.value(), null));
            if (!checked.isResolved()) {
                throw new NoScheduleFoundException(
                        checked.notFoundReason() == TargetNotFoundReason.NOT_A_TODO
                                ? InterpretationFailureReason.NO_TODO_CATEGORY
                                : InterpretationFailureReason.NOTHING_TO_CHANGE);
            }
        }
        ScheduleReader.Reading reading =
                new ScheduleReader.Reading(planned.event().toString(), model, promptVersion);
        return propose(
                        new Proposing(
                                userId,
                                now,
                                source,
                                List.of(),
                                null,
                                connectionId,
                                true,
                                true,
                                originalMessage,
                                null,
                                EarlierConversation.none(),
                                team,
                                asked,
                                membersOf(userId, asked)),
                        reading,
                        new InterpretedSchedules(List.of(event), false, null))
                .proposals();
    }

    /**
     * 에이전트가 고른 참여 요청에 답 카드 한 장. 늘 확인을 받는다 — 해석 길의 답 카드와 같다. {@code invite}는 부르는 쪽이
     * {@link OpenInvites#of}에서 이 사람 몫으로 꺼낸 것이어야 한다.
     *
     * @param answer {@code JOIN}·{@code DECLINE}, 모르면 {@code null}(카드가 두 버튼을 다 둔다)
     */
    public ScheduleProposal answerInviteForAgent(
            UUID userId,
            OpenInvites.Invite invite,
            String answer,
            double confidence,
            String originalMessage,
            String promptVersion,
            String model) {
        return proposals.save(ScheduleProposal.answeringInvite(
                userId,
                null,
                List.of(invite.scheduleId()),
                List.of(),
                answer,
                ProposalReviewReason.AUTOMATION_MODE,
                confidence,
                originalMessage,
                shownDraft(invite),
                new InterpretationTrace(promptVersion, model, null)));
    }

    /**
     * 한 요청을 제안으로 만드는 데 필요한 것.
     *
     * @param source 어디서 왔는지. 비어 있으면 직접 입력이고 모달리티에서 유도한다
     * @param fixedTarget 서버가 정해 둔 대상. 있으면 변경·하위 작업을 그 일정으로 못 박고 언제나 확인을 받는다
     * @param earlier 모델이 본 앞 턴. 번호를 이 표로 푼다
     * @param team 모임 연동에서 왔으면 그 모임. 개인 요청이면 비어 있다
     */
    private record Proposing(
            UUID userId,
            ZonedDateTime now,
            InterpretationSource source,
            List<InterpretationImage> images,
            String room,
            UUID connectionId,
            boolean acceptsStepEdits,
            boolean acceptsRenames,
            String originalMessage,
            UUID fixedTarget,
            EarlierConversation earlier,
            TeamRoute team,
            AskedTeams askedTeams,
            /** 고른 모임마다 멤버(나·차단 빼고). 읽은 이름을 그 모임의 사람에 맞춘다. */
            Map<UUID, List<AskedTeamMembers.Member>> askedMembers) {

        Proposing {
            askedMembers = askedMembers == null ? Map.of() : askedMembers;
        }
    }

    /**
     * 한 요청이 남긴 제안과 닫으라고 한 대기 카드. 둘 다 비면 {@link #propose}가 빈손으로 끝내므로 여기 오지 않는다(보기 곁의 빈 몫만
     * {@link #NOTHING}이다).
     */
    private record Proposed(List<ScheduleProposal> proposals, List<ScheduleProposal> dismissals) {

        static final Proposed NOTHING = new Proposed(List.of(), List.of());
    }

    private Proposed propose(Proposing request, ScheduleReader.Reading reading, InterpretedSchedules interpreted) {
        UUID userId = request.userId();
        ZonedDateTime now = request.now();
        List<InterpretationImage> inputImages = request.images();
        InterpretationSource source = request.source();
        String room = request.room();
        UUID connectionId = request.connectionId();
        boolean acceptsStepEdits = request.acceptsStepEdits();
        boolean acceptsRenames = request.acceptsRenames();
        if (request.fixedTarget() != null) {
            interpreted = new InterpretedSchedules(
                    interpreted.events().stream()
                            .map(event -> event.pinnedTo(request.fixedTarget()))
                            .toList(),
                    interpreted.truncated(),
                    null);
        }
        // 상한은 지시문으로도 걸지만 모델이 지킨다는 보장이 없다. 넘겨 온 것은 잘라 내고, 잘랐다는
        // 사실은 모델이 스스로 신고한 것과 같은 신호로 합친다.
        boolean truncated = interpreted.truncated() || interpreted.events().size() > maxEvents;
        // 두 겹으로 거른다. isComplete는 조치에 맞는 칸이 아예 오지 않은 응답을, describesSchedule은
        // 칸은 왔지만 쓸 값이 없는 초안을 걸러 낸다. 앞은 DB에 닿기 전이라 공짜다.
        // 앞 턴 번호를 먼저 푼다. 번호만 댄 변경은 조건이 비어 있어, 풀기 전에 거르면 "가리킨 것이 없다"로 버려진다.
        List<Aimed> aimedEvents = interpreted.events().stream()
                .limit(maxEvents)
                .map(event -> acceptsRenames ? event : event.withoutRenames())
                .map(event -> aim(userId, event, request.earlier()))
                .toList();
        // 대기 카드를 닫는 건은 제안이 되지 않는다 — 번호 말고는 조건이 없어 아래 거르기에 걸리므로 먼저 떼어 낸다. 같은 카드를 두 번
        // 가리켜도 한 번 닫는다.
        Map<UUID, ScheduleProposal> dismissing = new LinkedHashMap<>();
        aimedEvents.stream()
                .map(Aimed::dismisses)
                .filter(Objects::nonNull)
                .forEach(card -> dismissing.putIfAbsent(card.id(), card));
        List<ScheduleProposal> dismissals = List.copyOf(dismissing.values());
        List<Aimed> events = aimedEvents.stream()
                .filter(aimed -> aimed.dismisses() == null)
                .filter(aimed -> aimed.event().isComplete())
                // 종류 이름은 아직 맞추기 전이라 초안에서는 "바뀌는 것"으로 세지 않는다. 맞춘 뒤에 다시 본다.
                .filter(aimed ->
                        aimed.event().toDraft().describesSchedule(aimed.event().type())
                                || aimed.event().toDraft().unmatchedCategory() != null)
                .toList();
        TeamRoute team = request.team();
        if (team != null) {
            // **모임 연동은 새 일정만 올린다**(제안 P1, 10/05 받음). 메신저의 "회의 3시로 바꿔요" 같은 변경·취소는 대상 찾기를 모임
            // 일정으로 새로 짜야 해서 다음에 한다 — 지금 대상 찾기는 연동한 사람의 일정을 뒤져 남의 개인 일정을 고치게 된다.
            events = events.stream()
                    .filter(aimed -> aimed.corrects() == null && aimed.event().type() == ProposalType.CREATE)
                    .toList();
        }
        if (events.isEmpty() && !dismissals.isEmpty()) {
            return new Proposed(List.of(), dismissals);
        }
        if (events.isEmpty()) {
            // 분석은 "일정 얘기가 아니었다"가 성립하지 않는다 — 일정을 열어 놓고 부른 것이다. 내밀 것이 없었을 뿐이다.
            throw new NoScheduleFoundException(
                    request.fixedTarget() != null
                            ? InterpretationFailureReason.NOTHING_TO_CHANGE
                            : emptyHandedReason(interpreted.events()));
        }

        InterpretationInputKind inputKind =
                inputImages.isEmpty() ? InterpretationInputKind.TEXT : InterpretationInputKind.IMAGE;
        InterpretationSource origin = source != null ? source : InterpretationSource.direct(inputKind);
        // 자동화 정책은 출처만 보고(설정이 제공자 단위다), 대상 판정은 방까지 본다. 같은 사실의 두
        // 쓰임이라 값을 두 벌 만들지 않고 여기서 한 번만 엮는다.
        InterpretationOrigin requestOrigin = InterpretationOrigin.of(origin.value(), room);
        // 모델이 실제로 뭐라고 답했는지를 제안과 함께 남긴다. 없으면 잘못 읽힌 해석의 원인을 추론으로만
        // 좁혀야 한다 — 실제로 그런 일이 있었다.
        InterpretationTrace trace = new InterpretationTrace(reading.promptVersion(), reading.model(), reading.json());
        // 한 건뿐이면 묶을 것이 없다. 묶음 id를 비워 두면 예전부터 쌓여 있던 한 건짜리 행과 모양이 같다.
        // 모임을 여럿 골랐으면 새 일정 하나가 모임마다 제안 하나라 그것도 묶음이다.
        boolean perTeam = request.askedTeams().available().size() > 1
                && events.stream().anyMatch(aimed -> aimed.event().type() == ProposalType.CREATE);
        UUID groupId = events.size() > 1 || perTeam ? UuidV7.generate() : null;
        // 근거는 묶음이 아니라 제안마다 붙인다. 한 건짜리 해석에는 묶음 id가 없어서 묶음에 걸 수가
        // 없고, 걸려면 실체 없는 부모 행을 하나 만들어야 한다. 이유는 ScheduleProposal에 적어 뒀다.
        List<UUID> sourceAssetIds =
                inputImages.stream().map(InterpretationImage::assetId).toList();
        String originalMessage = request.originalMessage();

        List<ScheduleProposal> created = new ArrayList<>();
        // 건너뛴 까닭. 하나도 못 만들었을 때 사용자에게 할 말이 된다 — 먼저 걸린 것을 쓴다.
        InterpretationFailureReason skipped = null;
        for (Aimed aimed : events) {
            InterpretedSchedule event = aimed.event();
            if (aimed.corrects() != null) {
                ScheduleProposal correction =
                        correct(request, aimed.corrects(), event, groupId, truncated, originalMessage, trace);
                if (correction == null) {
                    // 코스를 고쳤는데 달라진 것이 없으면 바꿀 것이 없었던 것이다. 그 밖에는 고친 초안이 시작을 잃었다.
                    InterpretationFailureReason reason = event.type() == ProposalType.EDIT_COURSE
                            ? InterpretationFailureReason.NOTHING_TO_CHANGE
                            : InterpretationFailureReason.TIME_UNRESOLVED;
                    skipped = skipped == null ? reason : skipped;
                    continue;
                }
                created.add(correction);
                continue;
            }
            // 조치는 모델이 답한다. 정책에 넘기는 이유는 자동화 설정이 조치별로 판정하기 때문이다 —
            // 취소는 자동 모드에서도 묻고, 변경은 생성보다 높은 신뢰도를 넘어야 자동으로 넘어간다.
            ProposalType type = event.type();
            // 코스 고치기는 여정만 찾고, 코스에서 곳을 맞추고, 언제나 묻는다 — 길이 따로다.
            if (type == ProposalType.EDIT_COURSE) {
                try {
                    created.add(proposeCourseEdit(
                            request, aimed, groupId, truncated, sourceAssetIds, trace, origin, requestOrigin));
                } catch (NoScheduleFoundException nothing) {
                    skipped = skipped == null ? nothing.reason() : skipped;
                }
                continue;
            }
            if (type.touchesSteps()) {
                if (!acceptsStepEdits) {
                    skipped = skipped == null ? InterpretationFailureReason.NOTHING_TO_CHANGE : skipped;
                    continue;
                }
                // 담을 곳이 없으면 대상을 찾을 까닭도 없다. 찾기(임베딩)보다 먼저 끊는다. 정해 둔 대상은 찾지 않고, 그
                // 일정이 할 일인지는 대상을 확인할 때 소유자의 종류로 본다 — 부른 사람의 카테고리와는 상관없다.
                ScheduleReference pinned = event.targetReference();
                boolean fixed = pinned != null && pinned.isFixed();
                if (!fixed && !stepsLookup.hasTodoCategory(userId)) {
                    skipped = skipped == null ? InterpretationFailureReason.NO_TODO_CATEGORY : skipped;
                    continue;
                }
            }
            // 변경·취소·하위 작업만 대상을 찾는다. 생성에는 가리킬 일정이 없다.
            ScheduleReference reference = event.targetReference();
            ScheduleTargetResolution target;
            if (type == ProposalType.CREATE) {
                target = ScheduleTargetResolution.notFound();
            } else if (aimed.picked()) {
                // 사용자가 #으로 고른 일정. 사용자가 정한 대상이라 고칠 수 없어도 함께 온 조건으로 다른 일정을 찾지 않는다 — 까닭을 싣는다.
                reference = reference.fixedTo(aimed.pointed());
                target = targets.resolvePicked(userId, type, reference, now.toOffsetDateTime(), requestOrigin);
            } else if (aimed.pointed() != null) {
                // 앞 턴 번호가 가리킨 일정. 고칠 수 없게 됐으면(지웠음·보기만·함께하는 일정의 취소) 번호를 버리고 함께 온 조건으로 찾는다.
                ScheduleReference fixed = reference.fixedTo(aimed.pointed());
                ScheduleTargetResolution pinned =
                        targets.resolve(userId, type, fixed, now.toOffsetDateTime(), requestOrigin);
                if (pinned.isResolved() || pinned.notFoundReason() == TargetNotFoundReason.NOT_A_TODO) {
                    target = pinned;
                    reference = fixed;
                } else {
                    target = targets.resolve(userId, type, reference, now.toOffsetDateTime(), requestOrigin);
                }
            } else {
                target = targets.resolve(userId, type, reference, now.toOffsetDateTime(), requestOrigin);
            }
            StepPlan steps;
            try {
                steps = stepPlanOf(userId, event, type, target);
            } catch (NoScheduleFoundException nothing) {
                skipped = skipped == null ? nothing.reason() : skipped;
                continue;
            }
            type = steps.type();
            ScheduleDraft draft = changeDraftOf(userId, type, steps.draft(), target);
            boolean courseUnclear = false;
            if (type == ProposalType.CREATE) {
                // 날을 첫 날에 두기 전에 본다 — 둔 뒤에는 모델이 댄 날인지 서버가 둔 날인지 모른다.
                courseUnclear = draft.courseUnclear(now.getZone());
                // 모델이 지시문으로도 못 지킨 두 가지를 계산으로 바로잡는다. 겹침 찾기와 자동 반영보다 먼저다. 날 없이 말한 코스는
                // 여정의 첫 날에 둔다 — 카드가 처음부터 날마다 묶어 보여 준다.
                draft = draft.startingNoEarlierThan(now.toOffsetDateTime())
                        .endingAfterStartWhenAllDay()
                        .withUndatedStopsOnFirstDay(now.getZone());
            }
            if (!draft.describesSchedule(type)) {
                // 맞추지 못한 종류나 종일 일정에 온 분 이동을 빼고 나니 바꿀 것이 남지 않았다.
                skipped = skipped == null ? InterpretationFailureReason.NOTHING_TO_CHANGE : skipped;
                continue;
            }
            List<TeamRoute> routes = routesFor(type, team, request.askedTeams());
            if (routes.isEmpty()) {
                // 모임을 골라 새 일정을 말했는데 만들 수 있는 모임이 없다. 개인 일정으로 바꿔 내지 않는다.
                skipped = skipped == null ? InterpretationFailureReason.TEAM_UNAVAILABLE : skipped;
                continue;
            }
            for (TeamRoute route : routes) {
                ProposalReview review =
                        reviewOf(userId, origin, requestOrigin, type, reference, target, event, connectionId, route);
                // **새 칸을 쓰는 제안은 자동으로 반영하지 않는다**(2026-09-24 결정). 분 이동·새 제목·종류·"최근 일정"·회차 범위는
                // 운영에서 아직 재 보지 않은 칸이라 사용자가 한 번 보고 정한다. 이미 물을 까닭이 있으면 그대로 둔다.
                if (!review.requiresConfirmation() && usesNewFields(type, draft, target)) {
                    review = ProposalReview.requiring(ProposalReviewReason.AUTOMATION_MODE);
                }
                // 서버가 대상을 정해 둔 요청(분석)은 사용자가 눌러 부른 것이라 나오는 것을 언제나 보여 준다. 앞 턴 번호로 정한 대상도
                // 아직 운영에서 재 보지 않은 길이라 보여 준다.
                if (!review.requiresConfirmation()
                        && (request.fixedTarget() != null || (reference != null && reference.isFixed()))) {
                    review = ProposalReview.requiring(ProposalReviewReason.AUTOMATION_MODE);
                }
                // 변경이 정해진 대상에서 애매하면(여러 날 종일에 시각, 시각 없이 종일 풀기, 끝이 시작보다 앞, 반복에 날짜 못 박기, 회차
                // 겹침, 기념일에 시각 — 2026-09-29 결정) 자동으로 넣지 않고 묻는다. 물을 까닭이 없거나 자동화 설정의 일반 확인뿐일 때만이다 —
                // 더 구체적인 까닭(신뢰도·대상 찾기)을 덮으면 카드가 왜 물었는지를 잃는다. 반복 대상은 늘 일반 확인이라 그것은 덮는다.
                ChangeUnclearReason changeUnclear = null;
                if (type == ProposalType.UPDATE
                        && target.isResolved()
                        && (!review.requiresConfirmation()
                                || review.reason() == ProposalReviewReason.AUTOMATION_MODE)) {
                    changeUnclear = changeCheck
                            .unclearOf(
                                    userId,
                                    draft,
                                    target.scheduleIds(),
                                    target.snapshots(),
                                    reference == null ? null : reference.occurrenceScope())
                            .orElse(null);
                    if (changeUnclear != null) {
                        review = ProposalReview.requiring(ProposalReviewReason.CHANGE_UNCLEAR);
                    }
                }
                // 새 일정은 그 성격의 종류가 꼭 하나일 때만 자동으로, 그 종류로 넣는다(apply). 없거나 여럿이면 묻는다 — 여럿일 때 이름·많이
                // 쓴 것으로 짐작하지 않는다(2026-09-29 결정). 새 여정은 코스가 애매해도(날을 말하지 않음·기간 밖·잘림) 묻고, 둘 다면 코스
                // 쪽 사유다. 이미 물을 까닭이 있으면 그대로 둔다 — 덮으면 카드가 왜 물었는지를 잃는다.
                UUID soleCategory = null;
                // 모임 제안은 여기 오지 않는다 — 언제나 확인이다(reviewOf).
                if (!review.requiresConfirmation() && type == ProposalType.CREATE) {
                    soleCategory = soleCategories.soleFor(userId, draft.kind()).orElse(null);
                    if (draft.kind() == DraftCategoryKind.ITINERARY && courseUnclear) {
                        review = ProposalReview.requiring(ProposalReviewReason.COURSE_UNCLEAR);
                    } else if (soleCategory == null) {
                        review = ProposalReview.requiring(ProposalReviewReason.CATEGORY_UNCLEAR);
                    }
                }
                // 하위 작업의 사정(자리가 모자람, 일부를 못 찾음)은 자동화 설정보다 앞선다 — 사용자가 골라야
                // 하거나 봐야 할 것이 있다. 대상을 못 정한 경우는 이미 그 사유로 묻고 있다.
                if (steps.reviewReason() != null && target.isResolved()) {
                    review = ProposalReview.requiring(steps.reviewReason());
                }
                // **생성과 같은 뜻이다.** 한 입력에서 일정이 여섯 개 나오면 다섯 개까지만 제안이 되고
                // 잘렸다고 표시되는데, 대상을 상한까지만 잡은 변경·취소도 사용자에게는 같은 사실이다 —
                // 내민 것이 전부가 아니다.
                boolean cutShort = truncated || target.isTruncated();
                ScheduleProposal proposal = ScheduleProposal.pending(
                        userId,
                        groupId,
                        type,
                        // "내일 일정 전부 미뤄줘"처럼 한 마디가 여러 일정을 가리킬 수 있다. 그것은 애매한
                        // 것이 아니라 정해진 것이라, 후보가 아니라 대상으로 들어온다.
                        target.scheduleIds(),
                        target.candidateIds(),
                        review.reason(),
                        event.confidence(),
                        cutShort,
                        originalMessage,
                        sourceAssetIds,
                        draft,
                        trace,
                        steps.additions(),
                        steps.edits(),
                        steps.room(),
                        steps.movedToNote());
                // 어떻게 찾았는지를 남긴다. 찾다가 고장 난 제안을 AI를 다시 부르지 않고 같은 조건으로 다시
                // 찾으려면 조건과 출처가 제안에 있어야 한다. 생성에는 찾은 것이 없다.
                if (type != ProposalType.CREATE && reference != null) {
                    proposal = proposal.withTargetSearch(target.searchOf(reference, requestOrigin));
                }
                if (changeUnclear != null) {
                    proposal = proposal.withTargetSearch(proposal.targetSearch().withChangeUnclear(changeUnclear));
                }
                if (route != null) {
                    proposal = proposal.forTeam(
                            route.asked()
                                    ? ProposalTeam.asked(route.teamId(), askedSettings(request, route.teamId(), event))
                                    : ProposalTeam.of(
                                            route.teamId(), route.providerKey(), route.roomId(), route.roomName()));
                }
                if (review.requiresConfirmation()) {
                    created.add(proposals.save(proposal));
                    continue;
                }
                ScheduleProposal accepted = proposal.accepted();
                // 하위 작업을 건드리기 직전의 목록을 남긴다. 되돌리기의 재료다.
                if (type.touchesSteps()) {
                    accepted = accepted.withStepsBefore(stepsLookup.stepsOf(
                            userId, accepted.targetScheduleIds().getFirst()));
                }
                accepted = proposals.save(accepted);
                // 지우기 직전의 사본. 지운 뒤에는 어디에도 없다. 반영이 끝난 뒤에 붙여 저장한다 — 먼저 저장하면 반영이
                // 실패했을 때 지우지도 않은 일정을 "되돌릴 수 있다"고 말하게 된다.
                List<CancelledSchedule> copies = type == ProposalType.CANCEL
                        ? accepted.targetScheduleIds().stream()
                                .map(targetId -> cancelledSchedules.copyOf(userId, targetId))
                                .toList()
                        : List.of();
                apply(accepted, soleCategory);
                if (!copies.isEmpty()) {
                    accepted = proposals.save(accepted.withUndo(UndoRecord.of(copies, undoWindow.untilFromNow())));
                }
                created.add(accepted);
            }
        }
        if (created.isEmpty() && dismissals.isEmpty()) {
            throw new NoScheduleFoundException(
                    skipped == null ? InterpretationFailureReason.NOTHING_TO_CHANGE : skipped);
        }
        return new Proposed(List.copyOf(created), dismissals);
    }

    /**
     * 한 건이 누구의 제안이 되는지. 모임 연동의 방이면 그 모임 하나, AI 대화에서 모임을 고른 새 일정이면 고른 모임마다 하나, 그 밖에는
     * 개인 제안 하나({@code null})다. 모임을 골랐는데 만들 수 있는 모임이 없으면 비어 있다 — 그 새 일정은 빠진다. 변경·취소는 고른
     * 모임과 상관없이 개인 제안이다(고른 일정을 따른다, 화면 Q4).
     */
    /**
     * 참여 답 카드 — 대상이 정해진 요청마다 한 장(여럿이면 묶음), 정하지 못했으면 열린 요청을 후보로 든 고르기 카드 한 장. 늘 확인 받는다:
     * 불참은 만든 사람에게 알림이 가고, 남에게 닿는 일은 사람이 한 번 누른다(설계 Q1·Q4). 초안은 카드에 보일 제목·때다.
     */
    private List<ScheduleProposal> answerCards(UUID userId, InviteReplies.Reply reply, String originalMessage) {
        InterpretationTrace trace = new InterpretationTrace(reply.version(), reply.model(), reply.trace());
        if (reply.answered().isEmpty()) {
            return List.of(proposals.save(ScheduleProposal.answeringInvite(
                    userId,
                    null,
                    List.of(),
                    reply.candidates().stream()
                            .map(OpenInvites.Invite::scheduleId)
                            .toList(),
                    reply.candidateAnswer(),
                    ProposalReviewReason.TARGET_AMBIGUOUS,
                    reply.confidence(),
                    originalMessage,
                    shownDraft(null),
                    trace)));
        }
        UUID groupId = reply.answered().size() > 1 ? UuidV7.generate() : null;
        List<ScheduleProposal> cards = new ArrayList<>();
        for (InviteReplies.Answered answered : reply.answered()) {
            cards.add(proposals.save(ScheduleProposal.answeringInvite(
                    userId,
                    groupId,
                    List.of(answered.invite().scheduleId()),
                    List.of(),
                    answered.answer(),
                    ProposalReviewReason.AUTOMATION_MODE,
                    reply.confidence(),
                    originalMessage,
                    shownDraft(answered.invite()),
                    trace)));
        }
        return List.copyOf(cards);
    }

    /** 답 카드에 보일 제목·때. 만들 것이 아니다. 고르기 카드는 비어 있다(후보가 제 이름을 든다). */
    private static ScheduleDraft shownDraft(OpenInvites.Invite invite) {
        return invite == null
                ? new ScheduleDraft(
                        null, null, null, null, null, null, null, null, null, null, null, null, null, null, null)
                : new ScheduleDraft(
                        invite.title(),
                        invite.startAt(),
                        null,
                        null,
                        null,
                        null,
                        invite.allDay(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null);
    }

    /** 고른 모임마다 멤버. 고르지 않았으면 비어 있다(포트를 부르지 않는다). */
    private Map<UUID, List<AskedTeamMembers.Member>> membersOf(UUID userId, AskedTeams asked) {
        if (!asked.asked()) {
            return Map.of();
        }
        Map<UUID, List<AskedTeamMembers.Member>> members = new LinkedHashMap<>();
        for (UUID teamId : asked.available()) {
            members.put(teamId, askedTeamMembers.of(userId, teamId));
        }
        return members;
    }

    /** 모임 조각에 줄 이름 — 고른 모임들의 멤버 별명을 합친 것. */
    private static List<String> memberNames(Map<UUID, List<AskedTeamMembers.Member>> members) {
        Set<String> names = new LinkedHashSet<>();
        members.values().forEach(list -> list.forEach(member -> names.add(member.nickname())));
        return List.copyOf(names);
    }

    /** 이 모임에 만들 일정의 설정 — 읽은 것을 그 모임의 멤버에 맞춘다. */
    private static AskedTeamSettings askedSettings(Proposing request, UUID teamId, InterpretedSchedule event) {
        InterpretedNewSchedule schedule = event.schedule();
        InterpretedTeamAsk ask =
                schedule == null || schedule.team() == null ? InterpretedTeamAsk.none() : schedule.team();
        return ask.settingsFor(
                request.askedMembers().getOrDefault(teamId, List.of()), schedule == null ? null : schedule.kind());
    }

    private static List<TeamRoute> routesFor(ProposalType type, TeamRoute room, AskedTeams asked) {
        if (room != null || type != ProposalType.CREATE || !asked.asked()) {
            return java.util.Collections.singletonList(room);
        }
        return asked.available().stream().map(TeamRoute::asked).toList();
    }

    /**
     * 한 건의 앞 턴 번호를 모델이 본 표로 푼 것.
     *
     * @param event 번호를 비운 한 건. 번호를 풀지 못했으면 함께 온 조건으로, 그것도 없으면 "최근 일정"으로 찾는다
     * @param pointed 번호가 가리킨 일정. 없으면 평소처럼 찾는다
     * @param corrects 번호가 가리킨 <b>대기 중인 새 일정 제안</b>. 있으면 찾지 않고 그 초안을 고친 새 제안을 낸다
     * @param dismisses 번호로 취소한 <b>대기 중인 새 일정 제안</b>. 있으면 제안을 내지 않고 그 카드를 닫는다
     * @param picked 번호가 사용자가 {@code #}으로 고른 일정이다. 고칠 수 없어도 함께 온 조건으로 다른 일정을 찾지 않는다
     */
    private record Aimed(
            InterpretedSchedule event,
            UUID pointed,
            ScheduleProposal corrects,
            ScheduleProposal dismisses,
            boolean picked) {

        Aimed(InterpretedSchedule event, UUID pointed, ScheduleProposal corrects, ScheduleProposal dismisses) {
            this(event, pointed, corrects, dismisses, false);
        }

        static Aimed as(InterpretedSchedule event) {
            return new Aimed(event, null, null, null);
        }
    }

    /**
     * 앞 턴 번호를 푼다. 번호 표는 모델이 본 그대로다({@link EarlierConversation#item}).
     *
     * <ul>
     *   <li>일정 → 그 일정. 고칠 수 있는지는 찾을 때 본다
     *   <li>고른 일정({@code #}) → 그 일정. 고칠 수 없으면 다른 일정을 찾지 않고 까닭을 남긴다
     *   <li>대기 중인 새 일정 제안 + 변경 → 그 제안을 고친다
     *   <li>대기 중인 새 일정 제안 + 취소 → 그 카드를 닫는다("무시"와 같다). 하위 작업은 하지 않는다 — 번호를 버린다
     *   <li>그사이 수락된 새 일정 제안 → 만든 일정. 만든 일정이 없으면 번호를 버린다
     *   <li>없는 번호, 거절·고쳐진 제안 → 번호를 버린다
     * </ul>
     */
    private Aimed aim(UUID userId, InterpretedSchedule event, EarlierConversation earlier) {
        if (event.ref() == null || event.type() == ProposalType.CREATE) {
            return Aimed.as(event);
        }
        InterpretedSchedule unnumbered = event.unnumbered();
        EarlierItem item = earlier.item(event.ref()).orElse(null);
        if (item == null) {
            return Aimed.as(unnumbered);
        }
        if (item.kind() == EarlierItemKind.SCHEDULE) {
            return new Aimed(unnumbered, item.id(), null, null);
        }
        if (item.kind() == EarlierItemKind.PICKED) {
            return new Aimed(unnumbered, item.id(), null, null, true);
        }
        ScheduleProposal pointed = proposals
                .findByIdAndUserId(item.id(), userId)
                .filter(proposal -> proposal.type() == ProposalType.CREATE)
                .orElse(null);
        if (pointed == null) {
            return Aimed.as(unnumbered);
        }
        if (pointed.status() == ProposalStatus.PENDING) {
            return switch (event.type()) {
                    // 대기 중인 새 여정의 코스를 고쳐 말했으면("경포대는 빼줘") 초안의 코스를 고친 새 제안이다.
                case UPDATE, EDIT_COURSE -> new Aimed(unnumbered, null, pointed, null);
                case CANCEL -> new Aimed(unnumbered, null, null, pointed);
                default -> Aimed.as(unnumbered);
            };
        }
        if (pointed.status() == ProposalStatus.ACCEPTED) {
            UUID schedule =
                    createdSchedules.createdFrom(userId, List.of(pointed.id())).get(pointed.id());
            return schedule == null ? Aimed.as(unnumbered) : new Aimed(unnumbered, schedule, null, null);
        }
        return Aimed.as(unnumbered);
    }

    /**
     * 대기 중인 새 일정 제안을 고쳐 말했다("아니 4시로"). 옛 초안에 변경을 얹은 <b>새 일정 제안</b>을 이 요청의 것으로 내고
     * ({@link ScheduleDraft#correctedBy}, 확정 일정의 변경과 같은 시각 규칙), 옛 제안을 {@link ProposalStatus#CORRECTED}로 옮겨 새 제안을
     * 가리키게 한다. 옛 제안의 하위 작업·근거 사진은 그대로 옮긴다 — 초안은 그것들에서 나왔다.
     *
     * <p>언제나 확인을 받는다. 새 제안을 먼저 남기고 옛 제안을 옮긴다 — 그사이 사용자가 옛 제안을 수락했으면 옮기지 못하고, 새 제안은
     * 따로 남는다(이미 달력에 오른 것을 몰래 지우지 않는다). 고친 초안이 새 일정이 되지 못하면(시작이 없다) 빈손이다.
     */
    private ScheduleProposal correct(
            Proposing request,
            ScheduleProposal old,
            InterpretedSchedule change,
            UUID groupId,
            boolean truncated,
            String originalMessage,
            InterpretationTrace trace) {
        ZonedDateTime now = request.now();
        CourseEdits unmatchedCourse = CourseEdits.none();
        ScheduleDraft draft;
        if (change.type() == ProposalType.EDIT_COURSE) {
            // 코스는 여정 초안에만 있다. 여정이 아닌 초안의 "코스"를 고칠 수는 없다.
            ScheduleDraft before = old.proposedSchedule();
            if (before.kind() != DraftCategoryKind.ITINERARY) {
                return null;
            }
            CourseEdits.Corrected corrected =
                    change.courseChanges().edits().appliedTo(before.course(), before.firstDayIn(now.getZone()));
            if (!corrected.changed()) {
                return null;
            }
            draft = before.withCourse(corrected.course());
            unmatchedCourse = new CourseEdits(List.of(), corrected.unmatched(), List.of());
        } else {
            draft = old.proposedSchedule()
                    .correctedBy(change.toDraft(), now.getZone())
                    .startingNoEarlierThan(now.toOffsetDateTime())
                    .endingAfterStartWhenAllDay();
        }
        if (!draft.describesSchedule(ProposalType.CREATE)) {
            return null;
        }
        ScheduleProposal fresh = proposals.save(ScheduleProposal.pending(
                request.userId(),
                groupId,
                ProposalType.CREATE,
                List.of(),
                List.of(),
                ProposalReviewReason.AUTOMATION_MODE,
                change.confidence(),
                truncated,
                originalMessage,
                old.sourceAssetIds(),
                draft,
                trace,
                old.proposedSteps(),
                StepEdits.none(),
                null,
                old.stepsMovedToNote(),
                unmatchedCourse));
        proposals.markCorrected(old.id(), request.userId(), fresh.id());
        return fresh;
    }

    /**
     * 코스 고치기 한 건을 제안으로 남긴다. <b>언제나 확인을 받는다</b>(2026-09-29 결정 D12) — 자동 모드여도 반영하지 않는다.
     *
     * <ol>
     *   <li>여정을 찾는다({@link CourseTargets}) — 여행 이름으로, 앞 턴 번호로, 이름이 없으면 곳을 가진 여정으로(D10).
     *   <li>여정이 하나로 정해졌으면 그 코스에서 곳을 맞춘다(D11). 좁혀도 여럿이거나 없는 줄은 건너뛰고 까닭과 함께 남긴다
     *       ({@link ProposalReviewReason#COURSE_UNMATCHED}). 반영할 줄이 하나도 남지 않으면 제안이 되지 않는다.
     *   <li>정하지 못했으면 말한 그대로 담고 고를 후보를 내민다. 곳은 사용자가 여정을 고른 뒤 수락하는 순간 그 코스에서 찾는다.
     * </ol>
     *
     * <p>기간 밖의 날로 더하거나 옮기는 것도 받는다 — 새 여정의 코스와 같이 앱이 "기간 밖 코스"로 보여 준다.
     *
     * @throws NoScheduleFoundException 반영할 줄이 없다
     */
    private ScheduleProposal proposeCourseEdit(
            Proposing request,
            Aimed aimed,
            UUID groupId,
            boolean truncated,
            List<UUID> sourceAssetIds,
            InterpretationTrace trace,
            InterpretationSource origin,
            InterpretationOrigin requestOrigin) {
        InterpretedSchedule event = aimed.event();
        CourseEdits said = event.courseChanges().edits();
        UUID pointed = aimed.pointed() != null ? aimed.pointed() : request.fixedTarget();
        CourseTargets.Found found = new CourseTargets(targets, courses, targets.maximumCandidates())
                .find(request.userId(), event.targetReference(), pointed, said, request.now(), requestOrigin);
        ScheduleTargetResolution target = found.target();
        CourseEdits edits;
        ProposalReviewReason reason;
        if (found.course() != null) {
            edits = said.matchedAgainst(found.course());
            if (edits.isEmpty()) {
                throw new NoScheduleFoundException(InterpretationFailureReason.NOTHING_TO_CHANGE);
            }
            if (!edits.unmatched().isEmpty()) {
                reason = ProposalReviewReason.COURSE_UNMATCHED;
            } else {
                // 신뢰도가 모자라면 그 까닭을 남긴다. 넘었어도 묻는다 — 까닭은 자동화 모드다.
                ProposalReview review = reviewPolicy.review(
                        request.userId(), origin, ProposalType.EDIT_COURSE, event.confidence(), request.connectionId());
                reason = review.requiresConfirmation() ? review.reason() : ProposalReviewReason.AUTOMATION_MODE;
            }
        } else {
            edits = said;
            reason = target.unresolvedReason();
        }
        ScheduleProposal proposal = ScheduleProposal.pending(
                request.userId(),
                groupId,
                ProposalType.EDIT_COURSE,
                target.scheduleIds(),
                target.candidateIds(),
                reason,
                event.confidence(),
                truncated || target.isTruncated(),
                request.originalMessage(),
                sourceAssetIds,
                event.toDraft(),
                trace,
                List.of(),
                StepEdits.none(),
                null,
                0,
                edits);
        // 여행 이름 없이 찾았어도 찾은 사정(찾을 때 시각)은 남긴다. 조건이 없으면 다시 찾기는 되지 않는다.
        proposal = proposal.withTargetSearch(target.searchOf(found.reference(), requestOrigin));
        return proposals.save(proposal);
    }

    /**
     * 하위 작업 칸을 채운다. <b>생성</b>이면 함께 말한 줄을 요금제 한도까지 담고 넘친 줄은 메모로 보내고,
     * <b>하위 작업 조치</b>이면서 대상이 하나로 정해졌으면 지금 목록에 비춰 본다 — 말한 줄을 실제 줄로 찾고,
     * 이미 있는 줄은 빼고, 남은 자리를 잰다.
     *
     * <p>대상을 못 정했으면 비춰 볼 목록이 없다. 말한 그대로 담고, 사용자가 대상을 고른 뒤 반영하는 순간
     * 그 목록에서 찾는다.
     *
     * <p>할 것이 하나도 남지 않으면 {@link NoScheduleFoundException}으로 이 건을 건너뛰게 한다.
     */
    private StepPlan stepPlanOf(
            UUID userId, InterpretedSchedule event, ProposalType type, ScheduleTargetResolution target) {
        ScheduleDraft draft = event.toDraft();
        if (type == ProposalType.CREATE) {
            List<String> said = cleanedTitles(event.newScheduleSteps());
            if (said.isEmpty()) {
                return StepPlan.plain(type, draft);
            }
            // 작업 성격 카테고리가 없으면 하위 작업이 보일 자리가 없다. 버리지 않고 메모로 보낸다.
            if (!stepsLookup.hasTodoCategory(userId)) {
                return new StepPlan(
                        type,
                        draft.withNoteLines(NOTE_HEADING, said),
                        List.of(),
                        StepEdits.none(),
                        null,
                        said.size(),
                        null);
            }
            int max = stepsLookup.maxStepsFor(userId);
            if (said.size() <= max) {
                return new StepPlan(type, draft, said, StepEdits.none(), null, 0, null);
            }
            List<String> overflow = said.subList(max, said.size());
            return new StepPlan(
                    type,
                    draft.withNoteLines(NOTE_HEADING, overflow),
                    said.subList(0, max),
                    StepEdits.none(),
                    null,
                    overflow.size(),
                    null);
        }
        if (!type.touchesSteps()) {
            return StepPlan.plain(type, draft);
        }
        List<String> additions = cleanedTitles(event.stepChanges().additions());
        StepEdits edits = cleanedEdits(event.stepChanges().edits());
        if (target.scheduleIds().size() != 1) {
            return new StepPlan(type, draft, additions, edits, null, 0, null);
        }

        List<StepLine> current =
                stepsLookup.stepsOf(userId, target.scheduleIds().getFirst());
        StepEdits.Matched matched = edits.matchAgainst(current);
        List<String> present = current.stream().map(StepLine::title).toList();
        List<String> fresh =
                additions.stream().filter(step -> !present.contains(step)).toList();
        if (matched.edits().isEmpty() && fresh.isEmpty()) {
            throw new NoScheduleFoundException(InterpretationFailureReason.NOTHING_TO_CHANGE);
        }
        // 지우는 줄만큼 자리가 난다. "빨래 지우고 리허설 추가"는 꽉 찬 목록에서도 된다.
        int room = stepsLookup.maxStepsOn(userId, target.scheduleIds().getFirst())
                - (current.size() - matched.edits().removals().size());
        Integer stepRoom = null;
        ProposalReviewReason reason = null;
        if (!fresh.isEmpty() && room < fresh.size()) {
            if (room <= 0 && matched.edits().isEmpty()) {
                throw new NoScheduleFoundException(InterpretationFailureReason.STEPS_FULL);
            }
            stepRoom = Math.max(room, 0);
            reason = ProposalReviewReason.STEP_ROOM_SHORT;
            if (stepRoom == 0) {
                // 고칠 것은 있는데 더할 자리는 없다. 더하기는 빼고 고치기만 내민다 — 카드가 그 사실을 알린다.
                fresh = List.of();
            }
        }
        if (reason == null && !matched.unmatched().isEmpty()) {
            reason = ProposalReviewReason.STEPS_UNMATCHED;
        }
        ProposalType resolved = matched.edits().isEmpty() ? ProposalType.ADD_STEPS : ProposalType.EDIT_STEPS;
        return new StepPlan(resolved, draft, fresh, matched.edits(), stepRoom, 0, reason);
    }

    /**
     * 변경의 새 칸을 대상과 사용자 목록에 비춰 다듬는다.
     *
     * <ul>
     *   <li><b>종류 이름</b>을 사용자 종류로 맞춘다. 못 맞추면 그 항목만 빼고 이름을 남긴다 — 카드가 "‘{이름}’ 종류를
     *       찾지 못했어요"라고 알린다.
     *   <li>정해진 대상이 <b>전부 종일</b>이면 분 이동을 뺀다. 옮길 시각이 없다 — 반영하는 쪽도 같은 경우를
     *       {@code ALL_DAY_TIME_SHIFT}로 거절하지만, 알 수 있을 때 미리 빼 두면 되지 않을 제안을 내밀지 않는다.
     * </ul>
     */
    private ScheduleDraft changeDraftOf(
            UUID userId, ProposalType type, ScheduleDraft draft, ScheduleTargetResolution target) {
        if (type != ProposalType.UPDATE) {
            return draft;
        }
        ScheduleDraft changed = draft;
        if (changed.unmatchedCategory() != null) {
            String name = changed.unmatchedCategory();
            changed = changed.withCategory(
                    categoryNames.categoryNamed(userId, name).orElse(null), name);
        }
        if (changed.shiftsByMinutes()
                && !Boolean.FALSE.equals(changed.allDay())
                && target.isResolved()
                && target.scheduleIds().stream()
                        .map(target.snapshots()::get)
                        .allMatch(snapshot -> snapshot != null && snapshot.allDay())) {
            changed = changed.withoutTimeShift();
        }
        return changed;
    }

    /**
     * 3단계에 더한 칸을 쓰는 제안인지. 그런 제안은 자동으로 반영하지 않는다.
     *
     * <p>회차 범위({@code occurrenceScope})는 여기서 세지 않는다 — 그 칸이 뜻을 갖는 것은 대상이 반복 계열일 때뿐이고, 반복
     * 계열을 가리킨 제안은 이미 언제나 묻는다({@link #reviewOf}). 반복하지 않는 일정에 "이번 주 것만"이 붙었다고 자동 반영을
     * 막으면 지금 되는 변경이 괜히 묻게 된다.
     */
    private static boolean usesNewFields(ProposalType type, ScheduleDraft draft, ScheduleTargetResolution target) {
        if (type == ProposalType.CREATE) {
            return false;
        }
        return (type == ProposalType.UPDATE && draft.usesNewChangeFields()) || target.pickedBy() != null;
    }

    /** 앞뒤 공백을 떼고, 빈 줄과 같은 줄을 버리고, 한도 길이에서 자른다. */
    private List<String> cleanedTitles(List<String> titles) {
        int maxLength = stepsLookup.maxTitleLength();
        return titles.stream()
                .filter(title -> title != null && !title.isBlank())
                .map(String::strip)
                .map(title -> title.length() > maxLength
                        ? title.substring(0, maxLength).strip()
                        : title)
                .distinct()
                .toList();
    }

    private StepEdits cleanedEdits(StepEdits edits) {
        List<StepRename> renames = edits.renames().stream()
                .map(rename -> new StepRename(
                        rename.from(),
                        cleanedTitles(List.of(rename.to())).stream().findFirst().orElse(rename.to())))
                .toList();
        return new StepEdits(renames, edits.removals(), edits.checks(), edits.unchecks());
    }

    /** 메모로 보낸 하위 작업 위에 다는 줄. 성격을 바꿀 때 옮겨 적는 모양과 같다. */
    private static final String NOTE_HEADING = "—— 하위 작업";

    /**
     * 한 건의 하위 작업 사정. 조치가 여기서 바뀔 수 있다 — 고치자고 했지만 찾은 줄이 없고 더할 줄만 남으면
     * 옛 앱도 그리는 더하기가 된다.
     */
    private record StepPlan(
            ProposalType type,
            ScheduleDraft draft,
            List<String> additions,
            StepEdits edits,
            Integer room,
            int movedToNote,
            ProposalReviewReason reviewReason) {

        static StepPlan plain(ProposalType type, ScheduleDraft draft) {
            return new StepPlan(type, draft, List.of(), StepEdits.none(), null, 0, null);
        }
    }

    /**
     * 빈손으로 끝난 이유. <b>여기서만 알 수 있다</b> — 걸러 내고 나면 무엇이 왜 버려졌는지가 사라진다.
     *
     * <p>가르는 기준은 사용자가 고쳐 말할 것이다. 하나도 못 읽었으면 "무엇에 대한 약속인지"이고,
     * 읽은 것이 전부 변경이었으면 "언제로 옮길지"이며, 그 밖에는 "언제인지"다. 변경만 따로 두는 이유는
     * 그 경우 대상은 이미 말했고 비어 있는 것이 조치뿐이기 때문이다.
     */
    private static InterpretationFailureReason emptyHandedReason(List<InterpretedSchedule> dropped) {
        if (dropped.isEmpty()) {
            return InterpretationFailureReason.NOT_SCHEDULE_TALK;
        }
        boolean allUpdates = dropped.stream()
                .allMatch(event -> event.type() == ProposalType.UPDATE || event.type() == ProposalType.EDIT_COURSE);
        return allUpdates ? InterpretationFailureReason.NOTHING_TO_CHANGE : InterpretationFailureReason.TIME_UNRESOLVED;
    }

    /**
     * 대상을 정하지 못한 변경·취소는 자동화 설정과 무관하게 사용자에게 보낸다. 모르는 채로 반영하면
     * 엉뚱한 일정이 바뀌거나 사라지고, 사용자는 그런 일이 있었다는 것조차 모른다.
     *
     * <p><b>사유를 둘로 가르는 이유는 사용자가 할 일이 다르기 때문이다.</b> 고를 후보가 있으면
     * "어느 일정인지 골라 주세요"이고, 하나도 없으면 고를 것이 없어 "무엇을 말한 것인지 알려주세요"다.
     * 하나로 뭉치면 빈 목록을 띄우거나, 고를 수 있는데도 다시 보내라고만 하게 된다.
     */
    private ProposalReview reviewOf(
            UUID userId,
            InterpretationSource origin,
            InterpretationOrigin requestOrigin,
            ProposalType type,
            ScheduleReference reference,
            ScheduleTargetResolution target,
            InterpretedSchedule event,
            UUID connectionId,
            TeamRoute team) {
        double confidence = event.confidence();
        // 같은 방의 재공지는 자동화 설정보다 먼저 본다. 뒤에 두면 자동 모드에서 확정이 먼저 일어나고,
        // 그러면 사용자 달력에 같은 일정이 둘로 남은 다음에야 물어보게 된다. 모임 연동은 그 모임의 모임 일정과 견준다.
        if (type == ProposalType.CREATE
                && (team == null
                        ? duplicates.alreadyOnTheCalendar(
                                userId, requestOrigin, event.toDraft().startAt())
                        : teamDuplicates.alreadyInTeam(
                                team.teamId(), requestOrigin, event.toDraft().startAt()))) {
            return ProposalReview.requiring(ProposalReviewReason.DUPLICATE_SUSPECTED);
        }
        if (type != ProposalType.CREATE && !target.isResolved()) {
            return ProposalReview.requiring(target.unresolvedReason());
        }
        if (requiresHumanEyes(type, reference, target)) {
            return ProposalReview.requiring(ProposalReviewReason.AUTOMATION_MODE);
        }
        ProposalReview review = reviewPolicy.review(userId, origin, type, confidence, connectionId);
        // **반복 계열은 자동으로 반영하지 않는다.** "이번 회차만"인지 "모든 회차"인지는 수락하는 앱이 카드에서 골라
        // 보낸다(수락 본문의 occurrenceScope) — 자동 반영에는 고를 앱이 없고, 메신저로 들어온 "이번 주 회의 취소"를 옛 앱
        // 사용자에게 계열 전체로 적용하면 안 된다. 이미 물을 까닭이 있으면(신뢰도 미달 등) 그 까닭을 그대로 둔다 — 덮으면
        // 카드가 왜 물었는지를 잃는다.
        if (target.recurring() && !review.requiresConfirmation()) {
            return ProposalReview.requiring(ProposalReviewReason.AUTOMATION_MODE);
        }
        // **모임 연동은 모임 일정을 저절로 만들지 않는다**(2026-10-05 사용자 결정). 확신이 높아도 "AI가 찾은 일정"으로 올리고, 멤버가
        // 확인 시트에서 종류와 함께할 멤버를 골라 만든다. 이미 물을 까닭이 있으면(신뢰도 미달 등) 그 까닭을 그대로 둔다.
        if (team != null && !review.requiresConfirmation()) {
            return ProposalReview.requiring(ProposalReviewReason.AUTOMATION_MODE);
        }
        return review;
    }

    /**
     * 대상을 정했는데도 사람에게 보여야 하는 경우.
     *
     * <ul>
     *   <li><b>여러 건에 손대는 변경과 취소는 언제나 묻는다.</b> 무엇이 걸렸는지 사용자가 보고
     *       고를 수 있어야 한다.
     *   <li><b>취소는 범위가 "전부"이기만 해도 묻는다.</b> 한 건이어도 그렇다 — 지운 일정은 사라졌다는
     *       사실조차 보이지 않아서, 틀렸다는 것을 알아챌 길이 없다.
     * </ul>
     *
     * <p><b>변경에서 검색어를 따지지 않는다.</b> 예전에는 {@code query != null}일 때만 물었고, 근거는
     * "내일 일정 전부"라면 범위가 곧 답이라는 것이었다. 그 전제는 모델이 범위를 정확히 읽을 때만
     * 성립하는데 "내일 일정 다음주로 옮겨줘"는 한국어에서 모호하고 모델은 {@code ALL}로 읽는다.
     *
     * <p>이제 그 경우는 여기까지 오지 않는다 — {@code ResolveScheduleTarget}이 여럿에 걸리는 변경을
     * 아예 후보로 내밀어 사용자가 고르게 한다. 이 줄은 그 앞을 지나쳐 여러 대상이 확정되는 길이
     * 생기더라도 확인 없이 나가지 않게 받치는 자리다.
     */
    private static boolean requiresHumanEyes(
            ProposalType type, ScheduleReference reference, ScheduleTargetResolution target) {
        if (type == ProposalType.CREATE || reference == null) {
            return false;
        }
        boolean many = target.scheduleIds().size() > 1;
        if (type == ProposalType.CANCEL) {
            return many || reference.scope() == ReferenceScope.ALL;
        }
        return many;
    }

    /**
     * 확인 없이 지나가는 제안을 반영한다. 자동 확정은 사용자가 고를 기회 없이 지나가므로 미리 알림을 붙이지 않는다.
     *
     * <p><b>새 일정은 그 성격의 하나뿐인 종류({@code soleCategory})로 넣는다.</b> 판정할 때 읽은 것을 그대로 받는다 — 다시 읽으면
     * 그사이 종류가 바뀌었을 때 물었어야 할 제안을 종류 없이 넣는다. 하나가 아니면 여기 오기 전에 묻는 쪽으로 갔다
     * ({@link ProposalReviewReason#CATEGORY_UNCLEAR}). 여정은 여정 종류여야 코스가 코스로 남는다.
     */
    private void apply(ScheduleProposal accepted, UUID soleCategory) {
        if (accepted.type() == ProposalType.CREATE) {
            schedules.createFrom(
                    accepted,
                    soleCategory == null
                            ? ScheduleAcceptChoices.none()
                            : ScheduleAcceptChoices.ofCategory(soleCategory));
            return;
        }
        // 자동 확정에 오는 대상은 AI가 하나로 좁힌 것 하나뿐이다. 그래도 목록을 도는 이유는 대상이
        // 목록이라는 사실을 이 자리가 알 필요가 없기 때문이다 — 하나든 여럿이든 같은 코드가 된다.
        for (UUID targetId : accepted.targetScheduleIds()) {
            switch (accepted.type()) {
                case CREATE -> throw new IllegalStateException("CREATE has no target to apply to");
                case UPDATE -> mutations.update(accepted, targetId);
                case CANCEL -> mutations.cancel(accepted, targetId);
                case ADD_STEPS -> mutations.addSteps(accepted, targetId);
                case EDIT_STEPS -> mutations.editSteps(accepted, targetId);
                    // 코스 고치기는 언제나 묻는다(proposeCourseEdit). 여기 오지 않지만 반영하는 길은 수락과 같다.
                case EDIT_COURSE -> mutations.editCourse(accepted, targetId);
            }
        }
    }

    /** 메모가 없으면 보낸 글 그대로다. 있으면 적은 차례로 메모를 먼저 잇고 보낸 글을 마지막에 둔다. */
    private static String originalMessageOf(List<WrittenNote> memos, String text) {
        if (memos.isEmpty()) {
            return text;
        }
        List<String> parts =
                new ArrayList<>(memos.stream().map(WrittenNote::text).toList());
        if (text != null && !text.isBlank()) {
            parts.add(text);
        }
        return String.join("\n", parts);
    }

    /**
     * 말한 때를 사용자 시간대의 기준 시각으로. 없으면 지금이다. 지금보다 뒤로 오면(제공자·기기 시계가 앞선 경우) 지금으로 둔다 —
     * 아직 오지 않은 때를 기준으로 풀 수는 없다. 말마다 따로 본다.
     */
    private static ZonedDateTime referenceOf(Instant saidAt, ZonedDateTime now) {
        return saidAt == null || saidAt.isAfter(now.toInstant()) ? now : saidAt.atZone(now.getZone());
    }

    private InterpretedSchedules parse(String raw) {
        try {
            JsonNode root = objectMapper.readTree(stripCodeFence(raw));
            return new InterpretedSchedules(
                    readEvents(root), root.path("truncated").asBoolean(false), InterpretedSchedules.viewIn(root));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("AI returned an invalid schedule response", e);
        }
    }

    /**
     * 지시문은 {@code events} 배열을 요구하지만, 그것을 무시하고 일정 하나를 통째로 돌려주는 모델이
     * 있을 수 있다 — 응답 형식을 지원하지 않는 모델로 폴백할 수 있는 것과 같은 이유다. 그럴 때 해석
     * 전체를 버리는 대신 한 건짜리 배열로 읽는다. 코드펜스를 벗기는 일과 같은 성격의 방어다.
     */
    private List<InterpretedSchedule> readEvents(JsonNode root) throws JsonProcessingException {
        JsonNode events = root.get("events");
        if (events == null || !events.isArray()) {
            boolean looksLikeOneEvent =
                    root.hasNonNull("schedule") || root.hasNonNull("reference") || root.hasNonNull("action");
            return looksLikeOneEvent ? List.of(objectMapper.treeToValue(root, InterpretedSchedule.class)) : List.of();
        }
        List<InterpretedSchedule> parsed = new ArrayList<>();
        for (JsonNode event : events) {
            parsed.add(objectMapper.treeToValue(event, InterpretedSchedule.class));
        }
        return parsed;
    }

    /**
     * {@code response_format}을 붙인 뒤로 제공자는 맨 JSON을 돌려주지만, 그것을 지원하지 않는 모델로
     * 폴백할 수 있으므로 펜스를 벗기는 일은 남겨 둔다. 펜스가 없으면 그대로 통과한다.
     */
    private String stripCodeFence(String value) {
        String trimmed = value.trim();
        if (!trimmed.startsWith("```")) return trimmed;
        int firstNewLine = trimmed.indexOf('\n');
        int lastFence = trimmed.lastIndexOf("```");
        return trimmed.substring(firstNewLine + 1, lastFence).trim();
    }
}
