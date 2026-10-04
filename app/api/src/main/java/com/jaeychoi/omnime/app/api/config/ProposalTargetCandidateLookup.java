package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;

import lombok.RequiredArgsConstructor;

/**
 * 제안이 가리키거나 내민 일정을 모은다 — 고를 후보, 비슷한 일정, 그리고 대상. {@code domain:interpretation}과
 * {@code domain:schedule}을 엮는 자리라 {@code app:api}에 둔다 — 제안은 일정 id만 들고 있고 화면은 제목과 시각,
 * 종류가 필요하다.
 *
 * <p>목록 전체분을 <b>한 번에</b> 읽는다. 일정은 조회 하나, 카테고리는 사용자 목록 하나다. 후보마다 한 건씩
 * 읽으면 인박스 한 번이 N+1이 된다.
 *
 * <p><b>부른 사람이 볼 수 있는 일정</b>(소유한 것 + 함께하는 것)에서 찾는다 — 함께 편집하는 일정을 분석한 제안도 대상 정보(반복인지,
 * 어느 회차인지)를 싣는다. 종류는 <b>소유자의 종류</b>다. 함께하는 사람의 종류 칸은 그 사람의 분류일 뿐 일정의 동작을 정하지 않고,
 * 종류는 소유자만 바꾼다. 싣는 것은 제목·시각·종류뿐이라 가린 칸(메모·장소·하위 작업)은 나가지 않는다.
 *
 * <p>지워진 일정은 결과에서 빠질 뿐 오류가 아니다. 링크에 {@code ON DELETE CASCADE}가 걸려 있어 보통은
 * 링크부터 사라지지만, 사이에 지워진 경우까지 목록을 실패시킬 이유는 없다.
 */
@RequiredArgsConstructor
public class ProposalTargetCandidateLookup {

    private final ScheduleRepository schedules;
    private final ScheduleMembers members;
    private final ScheduleCategoryRepository categories;
    private final ScheduleCompletions completions;
    private final UserTimezoneResolver timezones;
    private final Clock clock;
    private final ScheduleOccurrenceOverrides occurrenceOverrides;
    /** 대기 중인 변경 제안이 대상마다 무엇을 남길지({@code targetAfter}). */
    private final ProposalChangePreview changePreview;

    /** 바뀐 뒤를 여정 종류 없이 세는 조립(시험). */
    public ProposalTargetCandidateLookup(
            ScheduleRepository schedules,
            ScheduleMembers members,
            ScheduleCategoryRepository categories,
            ScheduleCompletions completions,
            UserTimezoneResolver timezones,
            Clock clock,
            ScheduleOccurrenceOverrides occurrenceOverrides) {
        this(
                schedules,
                members,
                categories,
                completions,
                timezones,
                clock,
                occurrenceOverrides,
                new ProposalChangePreview(ItineraryCategories.NONE));
    }

    /** 키는 제안 id다. 가리키거나 내민 일정이 하나도 없는 제안은 키가 없다 — {@link Targets#NONE}으로 읽는다. */
    public Map<UUID, Targets> targetsByProposal(UUID userId, Collection<ScheduleProposal> proposals) {
        Collection<UUID> scheduleIds = proposals.stream()
                .flatMap(ProposalTargetCandidateLookup::idsOf)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (scheduleIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Schedule> byId = visibleTo(userId, scheduleIds);
        Map<UUID, CategoryType> kinds = kindsOf(userId, byId.values());
        Set<UUID> completed = completedTodos(byId.values(), kinds);
        ZoneId zone = timezones.timezoneOf(userId);
        Map<UUID, OccurrenceOverrides> overrides = occurrenceOverrides.of(byId.values().stream()
                .filter(ProposalTargetCandidateLookup::recurring)
                .map(Schedule::id)
                .toList());
        Map<UUID, ZoneId> ownerZones = new HashMap<>();
        return proposals.stream()
                .filter(proposal -> idsOf(proposal).findAny().isPresent())
                .collect(Collectors.toMap(
                        ScheduleProposal::id,
                        proposal -> new Targets(
                                candidatesOf(
                                        proposal.targetCandidateIds(),
                                        byId,
                                        kinds,
                                        completed,
                                        windowOf(proposal, zone),
                                        overrides),
                                candidatesOf(
                                        proposal.targetSearch().weakCandidateIds(),
                                        byId,
                                        kinds,
                                        completed,
                                        windowOf(proposal, zone),
                                        overrides),
                                proposal.targetScheduleIds().stream()
                                        .map(byId::get)
                                        .filter(Objects::nonNull)
                                        .anyMatch(ProposalTargetCandidateLookup::recurring),
                                occurrenceDateOf(proposal, byId, windowOf(proposal, zone), overrides),
                                afterOf(userId, proposal, byId, windowOf(proposal, zone), overrides, ownerZones))));
    }

    /**
     * 대기 중인 변경 제안의 <b>바뀐 뒤</b> — 대상·고를 후보·비슷한 일정마다, 반복이면 범위마다({@link ProposalChangePreview}). 반영과 같은
     * 계산이다. 이미 정해진 제안(수락·거절)에는 없다 — 지금 값에 한 번 더 얹은 모습은 아무 뜻이 없다.
     *
     * <p>가리킨 회차는 대상이면 찾을 때 고정한 날짜(없으면 {@link #occurrenceDateOf}와 같은 규칙), 후보면 후보가 보여 주는 회차다. 날은
     * 소유자의 시간대로 센다(반영과 같다). 함께 편집하는 사람의 제안은 종류를 빼고 센다 — 그 사람의 수락은 종류를 적지 않는다.
     */
    private List<ProposalChangePreview.After> afterOf(
            UUID userId,
            ScheduleProposal proposal,
            Map<UUID, Schedule> byId,
            OccurrenceWindow window,
            Map<UUID, OccurrenceOverrides> overrides,
            Map<UUID, ZoneId> ownerZones) {
        if (proposal.type() != ProposalType.UPDATE || proposal.status() != ProposalStatus.PENDING) {
            return List.of();
        }
        List<ProposalChangePreview.After> after = new ArrayList<>();
        idsOf(proposal).distinct().map(byId::get).filter(Objects::nonNull).forEach(schedule -> {
            OccurrenceOverrides existing = overrides.getOrDefault(schedule.id(), OccurrenceOverrides.none());
            LocalDate pointed = recurring(schedule) ? pointedOccurrenceOf(proposal, schedule, window, existing) : null;
            ScheduleDraft draft = schedule.userId().equals(userId)
                    ? proposal.proposedSchedule()
                    : proposal.proposedSchedule().withCategory(null, null);
            ZoneId zone = ownerZones.computeIfAbsent(schedule.userId(), timezones::timezoneOf);
            after.addAll(changePreview.of(draft, schedule, existing, zone, pointed));
        });
        return after;
    }

    /** 반복 대상의 가리킨 회차 — 찾을 때 고정한 날짜, 없으면 후보 시각과 같은 규칙으로 지금 센 회차. */
    private static LocalDate pointedOccurrenceOf(
            ScheduleProposal proposal, Schedule schedule, OccurrenceWindow window, OccurrenceOverrides overrides) {
        TargetSnapshot pinned = proposal.targetSearch().snapshots().get(schedule.id());
        if (pinned != null && pinned.occurrenceDate() != null) {
            return pinned.occurrenceDate();
        }
        return Candidate.of(schedule, null, false, window, overrides).occurrenceDate();
    }

    /**
     * 정해진 대상 중 첫 반복 계열에서 <b>가리킨 회차의 원래 날짜</b>(사용자 시간대). 찾을 때 고정해 둔 날짜가 있으면 그것 —
     * "이번 회차만" 반영이 쓰는 날짜와 같아야 한다. 고정하지 않은 옛 제안이면 후보 시각과 같은 규칙으로 지금 센다(기간을
     * 말했으면 그 안의 첫 회차, 아니면 지금 이후 다음 회차, 회차 예외 반영). 반복 대상이 없으면 비어 있다.
     */
    private static LocalDate occurrenceDateOf(
            ScheduleProposal proposal,
            Map<UUID, Schedule> byId,
            OccurrenceWindow window,
            Map<UUID, OccurrenceOverrides> overrides) {
        return proposal.targetScheduleIds().stream()
                .map(byId::get)
                .filter(Objects::nonNull)
                .filter(ProposalTargetCandidateLookup::recurring)
                .findFirst()
                .map(schedule -> {
                    TargetSnapshot pinned = proposal.targetSearch().snapshots().get(schedule.id());
                    if (pinned != null && pinned.occurrenceDate() != null) {
                        return pinned.occurrenceDate();
                    }
                    return Candidate.of(schedule, null, false, window, overrides.get(schedule.id()))
                            .occurrenceDate();
                })
                .orElse(null);
    }

    /**
     * 부른 사람이 볼 수 있는 일정. 소유한 것은 한 번에 읽고, 남은 것만 함께하는지 보고 소유자별로 읽는다 — 남는 것은 보통 분석한
     * 공유 일정 하나다.
     */
    private Map<UUID, Schedule> visibleTo(UUID userId, Collection<UUID> scheduleIds) {
        Map<UUID, Schedule> byId = schedules.findAllByIdInAndUserId(scheduleIds, userId).stream()
                .collect(Collectors.toMap(Schedule::id, Function.identity()));
        Map<UUID, List<UUID>> sharedByOwner = scheduleIds.stream()
                .filter(id -> !byId.containsKey(id))
                .flatMap(id -> members.accessOf(id, userId).stream())
                .collect(Collectors.groupingBy(
                        ScheduleAccess::ownerId, Collectors.mapping(ScheduleAccess::scheduleId, Collectors.toList())));
        sharedByOwner.forEach((ownerId, ids) ->
                schedules.findAllByIdInAndUserId(ids, ownerId).forEach(schedule -> byId.put(schedule.id(), schedule)));
        return byId;
    }

    /** 일정마다 소유자 종류의 성격. 종류가 없는 일정은 결과에 없다. */
    private Map<UUID, CategoryType> kindsOf(UUID userId, Collection<Schedule> found) {
        Map<UUID, CategoryType> own = categories.findAllByUserId(userId).stream()
                .collect(Collectors.toMap(ScheduleCategory::id, ScheduleCategory::type));
        Map<UUID, CategoryType> kinds = new HashMap<>();
        List<UUID> shared = new ArrayList<>();
        for (Schedule schedule : found) {
            if (!schedule.userId().equals(userId) || schedule.categoryId() == null) {
                // 남의 일정과 종류가 없는 내 일정(모임 일정은 성격이 일정에 적혀 있다)은 일정의 성격으로 본다.
                shared.add(schedule.id());
            } else if (schedule.categoryId() != null && own.containsKey(schedule.categoryId())) {
                kinds.put(schedule.id(), own.get(schedule.categoryId()));
            }
        }
        if (!shared.isEmpty()) {
            members.ownerCategoryTypesOf(shared).forEach((id, type) -> kinds.put(id, CategoryType.valueOf(type)));
        }
        return kinds;
    }

    private static Stream<UUID> idsOf(ScheduleProposal proposal) {
        return Stream.of(
                        proposal.targetCandidateIds(),
                        proposal.targetSearch().weakCandidateIds(),
                        proposal.targetScheduleIds())
                .flatMap(List::stream);
    }

    /** <b>제안이 정한 순서</b>대로. 지워진 일정은 빠진다. */
    private static List<Candidate> candidatesOf(
            List<UUID> ids,
            Map<UUID, Schedule> byId,
            Map<UUID, CategoryType> kinds,
            Set<UUID> completed,
            OccurrenceWindow window,
            Map<UUID, OccurrenceOverrides> overrides) {
        return ids.stream()
                .map(byId::get)
                .filter(Objects::nonNull)
                .map(schedule -> Candidate.of(
                        schedule,
                        kinds.get(schedule.id()),
                        completed.contains(schedule.id()),
                        window,
                        overrides.get(schedule.id())))
                .toList();
    }

    /**
     * 반복 계열의 어느 회차를 보여 줄지 정하는 기간. 제안이 기간을 말했으면 그 기간, 아니면 지금부터 끝이 열린
     * 기간이다.
     */
    private OccurrenceWindow windowOf(ScheduleProposal proposal, ZoneId zone) {
        ScheduleReference reference = proposal.targetSearch().reference();
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (reference == null || reference.from() == null) {
            return new OccurrenceWindow(now, reference == null ? null : reference.to(), zone);
        }
        return new OccurrenceWindow(reference.from(), reference.to(), zone);
    }

    /** 반복 계열의 회차를 고를 기간과, 날을 셀 사용자 시간대. {@code to}가 비었으면 끝이 열려 있다. */
    record OccurrenceWindow(OffsetDateTime from, OffsetDateTime to, ZoneId zone) {}

    /** 해낸 할 일 — 회차가 하나뿐인 할 일(TODO 종류)에 완료 기록이 있는 것. 대상 찾기가 낮추는 기준과 같다. */
    private Set<UUID> completedTodos(Collection<Schedule> found, Map<UUID, CategoryType> kinds) {
        List<UUID> todos = found.stream()
                .filter(schedule -> !recurring(schedule))
                .filter(schedule -> kinds.get(schedule.id()) == CategoryType.TODO)
                .map(Schedule::id)
                .toList();
        return todos.isEmpty() ? Set.of() : completions.completedAmong(todos);
    }

    private static boolean recurring(Schedule schedule) {
        return schedule.recurrence() != ScheduleRecurrence.NONE;
    }

    /**
     * 한 제안이 가리키거나 내민 일정들.
     *
     * @param candidates 고를 후보. 서버가 하나를 정하지 못했을 때만 차 있다
     * @param weakCandidates 문턱에 못 미친 비슷한 일정. 못 찾았을 때만 차 있다
     * @param targetRecurring 정해진 대상 중 반복 계열이 있는지. 바꾸면 모든 회차가 함께 바뀐다
     * @param targetOccurrenceDate 그 반복 대상에서 가리킨 회차의 날짜. 반복 대상이 없으면 비어 있다
     * @param after 대기 중인 변경 제안이 대상·후보마다 남길 모습. 그 밖에는 비어 있다
     */
    public record Targets(
            List<Candidate> candidates,
            List<Candidate> weakCandidates,
            boolean targetRecurring,
            LocalDate targetOccurrenceDate,
            List<ProposalChangePreview.After> after) {

        public static final Targets NONE = new Targets(List.of(), List.of(), false, null, List.of());

        public Targets {
            after = after == null ? List.of() : List.copyOf(after);
        }

        public Targets(List<Candidate> candidates, List<Candidate> weakCandidates, boolean targetRecurring) {
            this(candidates, weakCandidates, targetRecurring, null, List.of());
        }

        public Targets(
                List<Candidate> candidates,
                List<Candidate> weakCandidates,
                boolean targetRecurring,
                LocalDate targetOccurrenceDate) {
            this(candidates, weakCandidates, targetRecurring, targetOccurrenceDate, List.of());
        }
    }

    /**
     * 일정과 그 종류, 해낸 할 일인지. 종류가 없는 일정이면 {@code categoryKind}가 비어 있다.
     *
     * @param completed 회차가 하나뿐인 할 일에 완료 기록이 있는지. 앱이 줄 설명에 "완료"를 붙인다
     */
    public record Candidate(
            Schedule schedule,
            CategoryType categoryKind,
            boolean completed,
            /**
             * 화면에 보일 시각. 반복 계열은 <b>계열의 첫 회차가 아니라 가리킨 회차</b>다 — 2월에 등록한 생일이 9월
             * 요청의 후보로 "2월 9일"이라고 뜨면 사용자는 다른 일정인 줄 안다. 제안이 기간을 말했으면 그 안의 첫 회차,
             * 아니면 지금 이후 다음 회차이고, 계열이 끝났으면 첫 회차다. 회차 예외를 따른다(지운 회차는 건너뛰고 옮긴
             * 회차는 옮긴 시각). 반복하지 않으면 일정의 시각 그대로다.
             */
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            /** 반복 계열이면 가리킨 회차의 원래 날짜 — "이번 회차만" 수락에서 앱이 돌려보내는 키. 반복이 아니면 비어 있다. */
            LocalDate occurrenceDate) {

        public Candidate(Schedule schedule, CategoryType categoryKind, boolean completed) {
            this(schedule, categoryKind, completed, schedule.startAt(), schedule.endAt(), null);
        }

        public Candidate(
                Schedule schedule,
                CategoryType categoryKind,
                boolean completed,
                OffsetDateTime startAt,
                OffsetDateTime endAt) {
            this(schedule, categoryKind, completed, startAt, endAt, null);
        }

        static Candidate of(Schedule schedule, CategoryType categoryKind, boolean completed, OccurrenceWindow window) {
            return of(schedule, categoryKind, completed, window, null);
        }

        static Candidate of(
                Schedule schedule,
                CategoryType categoryKind,
                boolean completed,
                OccurrenceWindow window,
                OccurrenceOverrides overrides) {
            if (schedule.recurrence() == ScheduleRecurrence.NONE || schedule.startAt() == null) {
                return new Candidate(schedule, categoryKind, completed);
            }
            return ScheduleOccurrences.of(schedule, window.zone(), overrides)
                    .pointedBy(window.from(), window.to())
                    .map(occurrence -> new Candidate(
                            schedule,
                            categoryKind,
                            completed,
                            occurrence.startAt(),
                            schedule.endAt() == null && !occurrence.moved() ? null : occurrence.endAt(),
                            occurrence.originalDate()))
                    .orElseGet(() -> new Candidate(schedule, categoryKind, completed));
        }
    }
}
