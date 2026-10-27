package com.jaeychoi.omnime.domain.schedule.sharing;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetView;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 목록 조회에 <b>함께하는 일정</b>을 더한 저장소. 달력(기간·회차)·예정·밀린 일·검색의 유스케이스가 이것을 받는다 — 유스케이스는
 * 그대로 두고 무엇을 읽는지만 넓힌다.
 *
 * <p>소유한 일정은 원래 쿼리 그대로 읽고, 함께하는 일정은 {@link JoinedScheduleQueries}로 따로 읽어 같은 순서로 합친다. 함께하는
 * 일정이 없는 사람(대부분)은 멤버 표를 한 번 짚는 것이 더해지는 전부다.
 *
 * <p>함께하는 일정은 <b>보는 사람의 모습</b>으로 돌려준다({@link ScheduleMember#sees}) — 종류는 비어 있고 알림이 그 사람의
 * 것이며, 그 사람에게 가린 메모·장소는 비어 있다. 글자 검색도 가린 칸에서는 찾지 않는다. 종류는 소유자만 정하므로 밀린 일은
 * <b>소유자 종류의 성격</b>으로 고르고, 종류로 거르는 검색에는 함께하는 일정이 들지 않는다.
 *
 * <p>목록이 아닌 메서드는 소유자 기준 그대로 넘긴다. 쓰기가 멤버의 일정에 닿지 않게 하는 것은 이 저장소를 목록 유스케이스에만 주는
 * 것으로 지킨다. AI 대상 찾기는 이 저장소를 쓰지 않고, 편집자로 함께하는 일정만 따로 더한다({@code SharedTargetSchedules}).
 */
public class SchedulesWithJoined implements ScheduleRepository {

    private static final Comparator<Schedule> BY_START = Comparator.comparing(
                    (Schedule schedule) -> schedule.startAt().toInstant())
            .thenComparing(Schedule::id);
    private static final Comparator<Schedule> BY_DEADLINE_DESC = Comparator.comparing(
                    (Schedule schedule) -> deadlineOf(schedule).toInstant())
            .reversed();

    /** 공유받은 일정만 찾을 때 소유한 쪽. 전체 수를 0으로 두어 첫 페이지의 수가 공유받은 쪽만으로 더해진다. */
    private static final CursorPage<Schedule> NONE_OWNED = new CursorPage<>(List.of(), null, false, Optional.of(0L));

    private final ScheduleRepository owned;
    private final JoinedScheduleQueries joined;
    private final ScheduleMembers members;
    /** 밀릴 수 있는 성격 — 소유자 종류의 성격이 이 안에 있는 함께하는 일정만 밀린 일에 든다. */
    private final Set<String> deadlineCategoryTypes;
    /** 내가 주인인 모임 일정의 성격을 읽을 곳 — 모임 일정에는 종류가 없어 종류 id로는 밀린 일에 들지 않는다. */
    private final TeamScheduleRecords teamRecords;

    public SchedulesWithJoined(
            ScheduleRepository owned,
            JoinedScheduleQueries joined,
            ScheduleMembers members,
            Set<String> deadlineCategoryTypes,
            TeamScheduleRecords teamRecords) {
        this.owned = owned;
        this.joined = joined;
        this.members = members;
        this.deadlineCategoryTypes = deadlineCategoryTypes;
        this.teamRecords = teamRecords;
    }

    /** 모임 일정을 모르는 조립(밀린 일이 아닌 목록, 시험). */
    public SchedulesWithJoined(
            ScheduleRepository owned,
            JoinedScheduleQueries joined,
            ScheduleMembers members,
            Set<String> deadlineCategoryTypes) {
        this(owned, joined, members, deadlineCategoryTypes, TeamScheduleRecords.NONE);
    }

    @Override
    public List<Schedule> findOverlapping(UUID userId, OffsetDateTime from, OffsetDateTime to) {
        return merged(
                owned.findOverlapping(userId, from, to),
                userId,
                ids -> joined.findOverlapping(ids, from, to),
                BY_START);
    }

    @Override
    public List<Schedule> findCountingDaysStartedBefore(UUID userId, OffsetDateTime to) {
        return merged(
                owned.findCountingDaysStartedBefore(userId, to),
                userId,
                ids -> joined.findCountingDaysStartedBefore(ids, to),
                BY_START);
    }

    /**
     * {@code categoryIds}는 이 사람의 마감 종류다 — 소유한 일정만 이것으로 가른다. 비어 있어도 함께하는 일정은 소유자 종류의
     * 성격으로 가려 읽는다.
     */
    @Override
    public List<Schedule> findOverdue(
            UUID userId, Set<UUID> categoryIds, OffsetDateTime since, OffsetDateTime asOf, int limit) {
        List<Schedule> mine =
                categoryIds.isEmpty() ? List.of() : owned.findOverdue(userId, categoryIds, since, asOf, limit);
        Set<UUID> myTeamDeadlines = ownedTeamDeadlines(userId);
        Map<UUID, ScheduleMember> joinedIn = joinedWithDeadline(userId);
        if (joinedIn.isEmpty() && myTeamDeadlines.isEmpty()) {
            return mine;
        }
        List<Schedule> all = new ArrayList<>(mine);
        if (!myTeamDeadlines.isEmpty()) {
            List<UUID> overdueIds = joined.findOverdue(myTeamDeadlines, since, asOf, limit).stream()
                    .map(Schedule::id)
                    .toList();
            // 알림까지 주인의 모습으로 — 함께하는 쪽 조회는 알림을 비워 준다.
            all.addAll(overdueIds.isEmpty() ? List.of() : owned.findAllByIdInAndUserId(overdueIds, userId));
        }
        if (!joinedIn.isEmpty()) {
            all.addAll(seenBy(joinedIn, joined.findOverdue(joinedIn.keySet(), since, asOf, limit)));
        }
        all.sort(BY_DEADLINE_DESC);
        return all.size() > limit ? List.copyOf(all.subList(0, limit)) : List.copyOf(all);
    }

    @Override
    public long countOverdue(UUID userId, Set<UUID> categoryIds, OffsetDateTime since, OffsetDateTime asOf) {
        long mine = categoryIds.isEmpty() ? 0 : owned.countOverdue(userId, categoryIds, since, asOf);
        Set<UUID> myTeamDeadlines = ownedTeamDeadlines(userId);
        if (!myTeamDeadlines.isEmpty()) {
            mine += joined.countOverdue(myTeamDeadlines, since, asOf);
        }
        Map<UUID, ScheduleMember> joinedIn = joinedWithDeadline(userId);
        return joinedIn.isEmpty() ? mine : mine + joined.countOverdue(joinedIn.keySet(), since, asOf);
    }

    @Override
    public CursorPage<Schedule> findFromAnchor(UUID userId, OffsetDateTime anchor, int limit) {
        return mergedPage(
                owned.findFromAnchor(userId, anchor, limit),
                userId,
                all -> all,
                (ids, hidden) -> joined.findFromAnchor(ids, anchor, limit),
                anchor,
                limit,
                true);
    }

    @Override
    public CursorPage<Schedule> findAfterCursor(UUID userId, ScheduleCursor cursor, int limit) {
        return mergedPage(
                owned.findAfterCursor(userId, cursor, limit),
                userId,
                all -> all,
                (ids, hidden) -> joined.findAfterCursor(ids, cursor, limit),
                cursor.anchor(),
                limit,
                true);
    }

    @Override
    public CursorPage<Schedule> search(UUID userId, ScheduleSearchCriteria criteria, OffsetDateTime anchor, int limit) {
        return mergedPage(
                criteria.sharedOnly() ? NONE_OWNED : owned.search(userId, criteria, anchor, limit),
                userId,
                all -> inCategory(all, criteria.categoryId()),
                (ids, hidden) -> joined.search(ids, hidden, criteria, anchor, limit),
                anchor,
                limit,
                criteria.period() == SchedulePeriod.UPCOMING);
    }

    @Override
    public CursorPage<Schedule> searchAfterCursor(
            UUID userId, ScheduleSearchCriteria criteria, ScheduleCursor cursor, int limit) {
        return mergedPage(
                criteria.sharedOnly() ? NONE_OWNED : owned.searchAfterCursor(userId, criteria, cursor, limit),
                userId,
                all -> inCategory(all, criteria.categoryId()),
                (ids, hidden) -> joined.searchAfterCursor(ids, hidden, criteria, cursor, limit),
                cursor.anchor(),
                limit,
                criteria.period() == SchedulePeriod.UPCOMING);
    }

    private List<Schedule> merged(
            List<Schedule> mine,
            UUID userId,
            Function<Collection<UUID>, List<Schedule>> read,
            Comparator<Schedule> order) {
        Map<UUID, ScheduleMember> joinedIn = joinedBy(userId);
        if (joinedIn.isEmpty()) {
            return mine;
        }
        List<Schedule> theirs = read.apply(joinedIn.keySet());
        if (theirs.isEmpty()) {
            return mine;
        }
        List<Schedule> all = new ArrayList<>(mine);
        all.addAll(seenBy(joinedIn, theirs));
        all.sort(order);
        return List.copyOf(all);
    }

    /**
     * 두 커서 페이지를 하나로. 둘 다 같은 키({@code startAt, id})로 같은 방향이라, 각자 {@code limit}만큼 읽어 합친 뒤 앞에서
     * {@code limit}을 자르면 그것이 합친 목록의 그 페이지다 — 한쪽이 다음을 가졌다면 그쪽 혼자 {@code limit}을 채웠고, 잘린
     * 자리는 그 뒤로 넘어가지 않는다. 다음 커서는 합친 페이지의 마지막 항목에서 새로 만든다.
     *
     * <p>전체 수는 두 쪽이 모두 셌을 때만 더한다(검색의 첫 페이지, 글자 검색이 아닐 때).
     */
    private CursorPage<Schedule> mergedPage(
            CursorPage<Schedule> mine,
            UUID userId,
            UnaryOperator<Map<UUID, ScheduleMember>> choose,
            BiFunction<Collection<UUID>, Map<UUID, HiddenFields>, CursorPage<Schedule>> read,
            OffsetDateTime anchor,
            int limit,
            boolean ascending) {
        Map<UUID, ScheduleMember> joinedIn = choose.apply(joinedBy(userId));
        if (joinedIn.isEmpty()) {
            return mine;
        }
        Map<UUID, HiddenFields> hidden = joinedIn.values().stream()
                .filter(member -> !member.hidden().isEmpty())
                .collect(Collectors.toMap(ScheduleMember::scheduleId, ScheduleMember::hidden));
        CursorPage<Schedule> theirs = read.apply(joinedIn.keySet(), hidden);
        List<Schedule> all = new ArrayList<>(mine.content());
        all.addAll(seenBy(joinedIn, theirs.content()));
        all.sort(ascending ? BY_START : BY_START.reversed());
        boolean hasNext = all.size() > limit || mine.hasNext() || theirs.hasNext();
        List<Schedule> page = all.size() > limit ? all.subList(0, limit) : all;
        String nextCursor = hasNext && !page.isEmpty()
                ? new ScheduleCursor(
                                anchor, page.getLast().startAt(), page.getLast().id())
                        .encode()
                : null;
        Optional<Long> total =
                mine.totalElements().isPresent() && theirs.totalElements().isPresent()
                        ? Optional.of(mine.totalElements().get()
                                + theirs.totalElements().get())
                        : Optional.empty();
        return new CursorPage<>(page, nextCursor, nextCursor != null, total);
    }

    /** 내가 주인인 모임 일정 중 성격이 마감을 쓰는 것(할 일). 개인 일정은 종류 id로 고르지만 모임 일정은 성격으로 고른다. */
    private Set<UUID> ownedTeamDeadlines(UUID userId) {
        Set<TeamCategoryType> types =
                deadlineCategoryTypes.stream().map(TeamCategoryType::valueOf).collect(Collectors.toSet());
        return types.isEmpty() ? Set.of() : teamRecords.ownedOfTypes(userId, types);
    }

    private Map<UUID, ScheduleMember> joinedBy(UUID userId) {
        return members.joinedBy(userId).stream()
                .collect(Collectors.toMap(ScheduleMember::scheduleId, member -> member));
    }

    private Map<UUID, ScheduleMember> joinedWithDeadline(UUID userId) {
        Map<UUID, ScheduleMember> all = joinedBy(userId);
        if (all.isEmpty()) {
            return all;
        }
        Map<UUID, String> types = members.ownerCategoryTypesOf(all.keySet());
        return all.entrySet().stream()
                .filter(entry ->
                        types.containsKey(entry.getKey()) && deadlineCategoryTypes.contains(types.get(entry.getKey())))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /** 함께하는 일정에는 이 사람의 종류가 없다 — 종류로 거르면 하나도 들지 않는다. */
    private static Map<UUID, ScheduleMember> inCategory(Map<UUID, ScheduleMember> all, UUID categoryId) {
        return categoryId == null ? all : Map.of();
    }

    private static List<Schedule> seenBy(Map<UUID, ScheduleMember> joinedIn, List<Schedule> found) {
        return found.stream()
                .filter(schedule -> joinedIn.containsKey(schedule.id()))
                .map(schedule -> joinedIn.get(schedule.id()).sees(schedule))
                .toList();
    }

    private static OffsetDateTime deadlineOf(Schedule schedule) {
        return schedule.endAt() == null ? schedule.startAt() : schedule.endAt();
    }

    // 아래는 목록이 아니다 — 소유자 기준 그대로.

    @Override
    public Schedule save(Schedule schedule) {
        return owned.save(schedule);
    }

    @Override
    public Map<UUID, Long> countActiveByCategoryId(UUID userId) {
        return owned.countActiveByCategoryId(userId);
    }

    @Override
    public List<Schedule> findAllByCategoryId(UUID userId, UUID categoryId) {
        return owned.findAllByCategoryId(userId, categoryId);
    }

    @Override
    public Optional<Schedule> update(UUID id, UUID userId, UnaryOperator<Schedule> mutation) {
        return owned.update(id, userId, mutation);
    }

    @Override
    public Optional<Schedule> findByIdAndUserId(UUID id, UUID userId) {
        return owned.findByIdAndUserId(id, userId);
    }

    @Override
    public Optional<Schedule> findByExternalCalendar(UUID userId, ExternalCalendarLink link) {
        return owned.findByExternalCalendar(userId, link);
    }

    @Override
    public Optional<Schedule> findImported(UUID userId, String platform, String externalId) {
        return owned.findImported(userId, platform, externalId);
    }

    @Override
    public List<Schedule> reviveSyncDeleted(UUID userId, Collection<ExternalCalendarLink> links) {
        return owned.reviveSyncDeleted(userId, links);
    }

    @Override
    public Optional<Schedule> reviveImported(UUID userId, String platform, String externalId) {
        return owned.reviveImported(userId, platform, externalId);
    }

    @Override
    public int deleteAllImported(UUID userId, String platform) {
        return owned.deleteAllImported(userId, platform);
    }

    @Override
    public List<Schedule> findAllByIdInAndUserId(Collection<UUID> ids, UUID userId) {
        return owned.findAllByIdInAndUserId(ids, userId);
    }

    @Override
    public Map<UUID, UUID> findIdsByInterpretationIds(UUID userId, Collection<UUID> interpretationIds) {
        return owned.findIdsByInterpretationIds(userId, interpretationIds);
    }

    @Override
    public List<ScheduleTargetView> findTargetCandidates(UUID userId, ScheduleTargetQuery query) {
        return owned.findTargetCandidates(userId, query);
    }

    @Override
    public void deleteById(UUID id, ScheduleDeletion deletion) {
        owned.deleteById(id, deletion);
    }
}
