package com.jaeychoi.omnime.domain.schedule.sharing;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** 일정에 함께하는 사람과, 함께 보는 값의 마지막 수정. */
public interface ScheduleMembers {

    /** 이 사람이 이 일정에 닿는 자리. 소유자도 멤버도 아니면(또는 일정이 없으면) 비어 있다. */
    Optional<ScheduleAccess> accessOf(UUID scheduleId, UUID userId);

    Optional<ScheduleMember> find(UUID scheduleId, UUID userId);

    /** 들어온 순. */
    List<ScheduleMember> membersOf(UUID scheduleId);

    /**
     * 이 사람이 함께하는 일정 전부(소유한 것 제외), 각자의 알림과 함께. 목록 조회가 소유한 일정에 이것을 더한다.
     */
    List<ScheduleMember> joinedBy(UUID userId);

    /** 일정마다 함께하는 사람 수(소유자 제외). 없는 일정은 결과에 없다. */
    Map<UUID, Integer> countsOf(Collection<UUID> scheduleIds);

    /**
     * 일정마다 먼저 들어온 사람 {@code limit}명의 id(소유자 제외), 들어온 차례(같으면 id 차례). 일정 수와 상관없이 조회 하나다.
     * 함께하는 사람이 없는 일정은 결과에 없다. 탈퇴·익명화된 사람도 멤버 줄이 남아 있으면 들어간다 — 사람 수와 맞춘다.
     */
    Map<UUID, List<UUID>> firstMemberIdsOf(Collection<UUID> scheduleIds, int limit);

    /**
     * 일정마다 <b>소유자 종류의 성격</b>({@code PLAIN}·{@code TODO}·{@code CHALLENGE}·{@code ANNIVERSARY}). 종류가 없는 일정은
     * 결과에 없다. 함께하는 사람에게는 소유자 종류의 이름·색·id가 아니라 이것만 간다 — 일정의 동작(체크·연속·D-day)은 성격이
     * 정하고, 종류 이름은 소유자의 것이다.
     *
     * <p><b>모임 일정이면 일정에 적힌 성격</b>({@code team_schedules.kind})이다 — 모임 일정에는 개인 종류가 없다. 그래서 이것이 곧
     * "이 일정의 성격"이고, 주인에게도 같은 값이다. 함께하는 챌린지·밀린 일·코스·AI가 이것으로 성격을 가른다.
     */
    Map<UUID, String> ownerCategoryTypesOf(Collection<UUID> scheduleIds);

    /** 이 사람의 카테고리·알림을 통째로 바꾼다. 멤버가 아니면 아무 일도 없다. */
    void savePreferences(UUID scheduleId, UUID userId, UUID categoryId, List<Integer> reminderMinutesBeforeList);

    /** 나가기·빼기. 이미 없으면 거짓이다. */
    boolean remove(UUID scheduleId, UUID userId);

    /**
     * 계열을 나눴다. 뒷부분도 같은 사람들과 함께 본다 — 편집자가 "이후 전부"를 바꿨다고 다른 사람 달력에서 뒷부분이
     * 사라지면 안 된다. 각자의 알림도 옮긴다.
     */
    void copyMembers(UUID fromScheduleId, UUID toScheduleId);

    /** 함께 보는 값이 바뀌었다. 일정 행의 {@code @Version}은 건드리지 않는다 — 누가 체크했다고 편집 중인 사람이 충돌하지 않게. */
    void markEdited(UUID scheduleId, UUID userId, Instant at);

    Optional<LastEdit> lastEditOf(UUID scheduleId);

    /**
     * 이 사람이 아닌 누군가가 글(제목·메모·장소·하위 작업)을 쓴 일정 — 남이 소유한 일정(공유받은 일정·남이 만든 모임 일정), 다른 사람이 고친 수정 기록이
     * 있는 내 일정(근무도 기록이 말할 때만). 근무표가 만든 근무라는 것만으로는 들지 않는다 — Omni는 근무의 자유 글을 모델에게 싣지 않는다. 체크·각자의 알림은 글이 아니라 세지 않는다(수정 기록에 없다). 지운 일정도 본다.
     * 결과는 받은 id 중 그런 것뿐이고, 없는 id는 들지 않는다. Omni가 남의 글을 읽은 턴을 가르는 데 쓴다.
     */
    Set<UUID> writtenByOthers(UUID userId, Collection<UUID> scheduleIds);

    /**
     * 일정 행의 버전. 앱이 수정할 때 자기가 본 버전을 실어 보내면, 그 사이 누가 바꿨는지 가른다. 체크·각자의 알림은
     * 버전을 올리지 않는다. 일정이 없으면 비어 있다.
     */
    Optional<Long> versionOf(UUID scheduleId);

    /** 사람들의 닉네임. 없는(탈퇴 뒤 지워진) 사람은 결과에 없다. */
    Map<UUID, String> nicknamesOf(Collection<UUID> userIds);
}
