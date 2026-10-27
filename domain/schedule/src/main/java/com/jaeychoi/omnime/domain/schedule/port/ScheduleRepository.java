package com.jaeychoi.omnime.domain.schedule.port;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetView;
import com.jaeychoi.omnime.support.common.CursorPage;

public interface ScheduleRepository {

    /** 전체 저장(insert/update)과 알림 목록 반영을 한 단위로 처리한다. */
    Schedule save(Schedule schedule);

    /**
     * 새 일정 여러 개를 한 트랜잭션(부르는 쪽의 것이 있으면 그 안)에 넣는다. 일정 행과 알림 행을 각각 묶어 보낸다 — 캘린더 동기화가
     * 200개씩 들어오는데, {@link #save}는 행마다 읽고 곧바로 내보내 하나도 묶이지 않는다.
     *
     * <p><b>모두 새 일정이어야 한다.</b> 같은 외부 캘린더 짝이 이미 있으면 유니크 인덱스가 막아 전부 되돌아간다 — 부르는 쪽이
     * {@link #findAllByExternalCalendar}로 먼저 걸러 낸다. 기본 구현은 하나씩 저장한다(대역).
     */
    default List<Schedule> insertAll(List<Schedule> schedules) {
        return schedules.stream().map(this::save).toList();
    }

    /**
     * 카테고리별 살아 있는 일정 수. 카테고리를 지울지 정하는 화면이 쓴다.
     *
     * <p>지운 일정은 세지 않는다 — 휴지통에 있는 것 때문에 "0개"가 아니면 지울 후보를 찾을 수 없다.
     * 카테고리가 붙지 않은 일정은 결과에 없다.
     */
    Map<UUID, Long> countActiveByCategoryId(UUID userId);

    /** 한 종류를 쓰는 살아 있는 일정 전부. 성격을 바꿀 때 이것들을 정리한다. */
    List<Schedule> findAllByCategoryId(UUID userId, UUID categoryId);

    /**
     * 마감이 {@code since} 이후이고 {@code asOf}보다 앞인데 아직 완료 기록이 없는 일정. 마감이 늦은 것부터 준다.
     *
     * <p>반복하는 일정은 빼고 센다 — 반복의 지난 회차는 오늘로 넘어오지 않는다. 그래서 회차가 하나뿐이고,
     * 완료 기록이 하나라도 있으면 끝낸 것이다.
     */
    List<Schedule> findOverdue(
            UUID userId, Set<UUID> categoryIds, OffsetDateTime since, OffsetDateTime asOf, int limit);

    /** 상한에 잘리기 전의 전체 수. 화면의 "밀린 일 3"이 이 값을 쓴다. */
    long countOverdue(UUID userId, Set<UUID> categoryIds, OffsetDateTime since, OffsetDateTime asOf);

    /**
     * 이 사용자의 일정 하나를 읽어 {@code mutation}을 적용하고 저장한다. 그 일정이 없으면 빈 값이다.
     *
     * <p><b>읽기와 쓰기를 나누어 부를 수 없어서 있는 메서드다.</b> 나누면 두 요청이 같은 행을 읽고
     * 각자 고친 뒤 각자 통째로 덮어써서, 둘 다 200을 받고도 한쪽의 수정이 사라진다(lost update).
     * 트랜잭션을 넓히는 것으로는 풀리지 않는다 — READ COMMITTED에서 두 트랜잭션은 서로의 커밋 전
     * 상태를 각자 읽고 각자 쓴다. 막는 것은 <b>쓰기가 "내가 읽은 그 행"에만 닿는다는 조건</b>이고,
     * 그 조건은 읽기와 쓰기가 한 자리에 있어야 걸 수 있다.
     *
     * <p>그 사이에 다른 요청이 같은 행을 고쳤으면 이 호출은 <b>진다</b>. 구현은 그때
     * {@link org.springframework.dao.OptimisticLockingFailureException}에 해당하는 실패를 올리고,
     * 부르는 쪽은 다시 읽어 다시 시도한다.
     */
    Optional<Schedule> update(UUID id, UUID userId, UnaryOperator<Schedule> mutation);

    /** 소유자까지 함께 확인한다. 다른 사용자의 일정이면 빈 값이다. */
    Optional<Schedule> findByIdAndUserId(UUID id, UUID userId);

    /**
     * 외부 캘린더의 그 이벤트와 짝지어진 일정. 사용자마다 하나뿐이고, 유니크 인덱스가 그것을 지킨다.
     *
     * <p>같은 이벤트를 두 번 만들지 않기 위한 조회다. 동기화가 일정을 만들 때 <b>서버는 만들었는데
     * 클라이언트가 응답을 못 받는</b> 일이 있고(해독 실패·시간 초과), 그때 다시 보낸 요청이 두 번째
     * 행을 만들면 사용자 달력에 같은 약속이 두 벌로 남는다.
     */
    Optional<Schedule> findByExternalCalendar(UUID userId, ExternalCalendarLink link);

    /** {@link #findByExternalCalendar}를 여럿에 한 번에. 찾은 것만 돌려주고 순서는 정하지 않는다. 기본 구현은 하나씩 찾는다(대역). */
    default List<Schedule> findAllByExternalCalendar(UUID userId, Collection<ExternalCalendarLink> links) {
        return links.stream()
                .map(link -> findByExternalCalendar(userId, link))
                .flatMap(Optional::stream)
                .toList();
    }

    /**
     * 동기화가 지운({@code SYNC}) 일정 중 이 기기 캘린더 짝을 아직 가진 것을 되살려 돌려준다 — 동기화를 끄고 다시 켜 같은 이벤트를
     * 가져오면 새 일정을 만들지 않고 같은 id로 돌아온다. 짝을 찾는 {@link #findByExternalCalendar} 앞에 부른다. 사람이 지운 일정은
     * 짝이 풀려 있어 되살아나지 않는다 — Omnime의 지우기는 원본까지 간다.
     */
    List<Schedule> reviveSyncDeleted(UUID userId, Collection<ExternalCalendarLink> links);

    /**
     * 동기화가 지운, 그 외부 캘린더 이벤트에서 가져온 일정을 되살린다({@link #findImported}의 짝). 가져오기 연결을 끊었다 다시 이으면
     * 같은 예약이 같은 id로 돌아온다. 없으면 빈 값이다.
     */
    Optional<Schedule> reviveImported(UUID userId, String platform, String externalId);

    /**
     * 그 외부 캘린더 이벤트에서 가져온 일정. {@code platform}과 {@code externalId}는 가져올 때 {@link
     * com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin}에 적은 제공자 키와 이벤트 id다.
     *
     * <p>가져오기의 짝은 동기화 쪽 대응표가 들고 있다. 이 조회는 그 대응표를 적기 전에 멈춘 동기화가
     * 남긴 일정을 다시 찾는 데 쓴다 — 못 찾으면 다음 동기화가 같은 예약을 한 벌 더 만들고, 사용자는
     * 읽기 전용이라 그것을 지울 수도 없다.
     */
    Optional<Schedule> findImported(UUID userId, String platform, String externalId);

    /**
     * 그 제공자에서 가져온 이 사용자의 일정을 전부 지우고 지운 수를 돌려준다. 가져오기 연결을 끊을 때
     * 쓴다 — 원본을 더는 따라가지 못하는 읽기 전용 일정은 틀린 채로 남아 사용자가 지울 수도 없다.
     *
     * <p>{@link #deleteById}처럼 지움 표시만 한다({@code SYNC}, 끊은 사람).
     */
    int deleteAllImported(UUID userId, String platform);

    /**
     * 주어진 id 중 이 사용자의 것만 돌려준다. 순서는 보장하지 않는다 — 부르는 쪽이 원하는 차례를 안다.
     *
     * <p>제안이 내민 후보를 화면에 그리려면 제목과 시각이 필요한데, 후보마다 한 건씩 읽으면 인박스
     * 한 번이 N+1이 된다.
     *
     * <p>삭제 대기 모임의 일정({@code team_hidden_at})은 빠진다 — 달력 보기·AI 대상 어디에서도 보이지 않는다.
     */
    List<Schedule> findAllByIdInAndUserId(Collection<UUID> ids, UUID userId);

    /**
     * 그 해석들로 만들어진 일정의 id. 키는 해석 id다.
     *
     * <p>수락한 제안에서 실제 일정으로 건너가기 위한 것이다 — 제안은 자기가 무엇이 되었는지 모르고,
     * 링크는 일정 쪽 {@code interpretationId}에만 있다. 아직 수락하지 않은 제안은 결과에 없다.
     */
    Map<UUID, UUID> findIdsByInterpretationIds(UUID userId, Collection<UUID> interpretationIds);

    /**
     * {@code COALESCE(endAt, startAt) > anchor}인, 즉 아직 끝나지 않은 일정을 {@code startAt ASC, id
     * ASC}로 최대 {@code limit}개 반환한다. 첫 페이지(커서 없음) 조회에 쓴다.
     */
    CursorPage<Schedule> findFromAnchor(UUID userId, OffsetDateTime anchor, int limit);

    /**
     * {@code COALESCE(endAt, startAt) > cursor.anchor()}이면서 {@code (startAt, id) >
     * (cursor.startAt(), cursor.id())}인 일정을 {@code startAt ASC, id ASC}로 최대 {@code limit}개
     * 반환한다. 같은 시각에 시작하는 일정이 흔해서 id를 타이브레이커로 쓴다. {@code anchor}는 페이지가
     * 넘어가도 첫 페이지 기준 그대로 유지해야 이미 끝난 일정이 뒤늦게 끼어들지 않는다.
     */
    CursorPage<Schedule> findAfterCursor(UUID userId, ScheduleCursor cursor, int limit);

    /**
     * {@code [from, to)}와 겹치는 일정을 {@code startAt ASC, id ASC}로 전부 반환한다. 페이징하지 않는다
     * — 호출자가 조회 기간 상한을 강제한다.
     *
     * <p>두 가지 조건 중 하나만 맞으면 포함한다.
     *
     * <ul>
     *   <li>단일 일정: {@code startAt < to AND COALESCE(endAt, startAt) > from}
     *   <li>반복 계열: {@code recurrence <> NONE AND startAt < to AND (recurrenceEndAt IS NULL OR
     *       recurrenceEndAt >= from)}
     * </ul>
     *
     * <p>반복 계열은 첫 회차가 기간보다 한참 앞서도 기간 안에 회차가 있을 수 있으므로 겹침 판정으로는
     * 걸러진다. 회차로 펼치지 않고 계열 행을 한 번만 반환한다 — 펼치는 일은 클라이언트가 한다.
     */
    List<Schedule> findOverlapping(UUID userId, OffsetDateTime from, OffsetDateTime to);

    /**
     * {@code to}보다 먼저 시작한 <b>며칠째 기념일</b>(반복 없이 회차 목록을 든 일정). 100일·1000일 회차는 첫날에서 한참
     * 뒤에 오므로 기간 겹침으로는 걸리지 않는다 — 기간 안의 회차를 펼칠 때 따로 읽는다.
     */
    List<Schedule> findCountingDaysStartedBefore(UUID userId, OffsetDateTime to);

    /**
     * {@code criteria}에 맞는 일정을 최대 {@code limit}개 반환한다. 검색의 첫 페이지(커서 없음)에 쓴다.
     *
     * <p>세 조건은 AND로 묶인다.
     *
     * <ul>
     *   <li>{@code text}: {@code title}·{@code location}·{@code description} 중 하나에 부분 일치.
     *       대소문자를 가리지 않고, 사용자가 넣은 {@code %}/{@code _}는 와일드카드가 아니라 그 문자
     *       자체로 다룬다.
     *   <li>{@code categoryId}: 정확히 일치. 비어 있으면 모든 카테고리.
     *   <li>{@code period}: {@code anchor}를 기준으로 {@code UPCOMING}은 아직 끝나지 않은 일정,
     *       {@code PAST}는 이미 끝난 일정이다. 두 값은 서로의 여집합이므로 {@code ALL}은 정확히 그
     *       합집합이다.
     * </ul>
     *
     * <p>정렬은 {@code period}가 정한다 — {@code UPCOMING}은 {@code startAt ASC, id ASC}, 나머지는
     * {@code startAt DESC, id DESC}다. 같은 시각에 시작하는 일정이 흔해서 id를 타이브레이커로 쓴다.
     *
     * <p>반복 계열은 {@code startAt}이 첫 회차의 시각일 뿐이라 그것만으로 끝났는지 판정하면 아직
     * 돌고 있는 계열이 {@code PAST}로 빠진다. 계열은 {@code recurrenceEndAt}으로 판정한다 — 비어
     * 있으면 끝나지 않는 계열이라 언제나 {@code UPCOMING}이다. 회차로 펼치지 않으므로 정렬 위치는
     * 여전히 계열의 {@code startAt}이다.
     *
     * <p>돌려주는 페이지는 {@code totalElements}를 채운다 — {@code limit}과 무관하게 조건에 맞는 전체
     * 개수다. 클라이언트가 "37개 찾았어요"를 그릴 수 있어야 해서 목록과 별개로 한 번 더 센다. 세는
     * 조건은 목록을 고르는 조건과 같은 것이어야 하므로 구현은 조건절을 한 곳에서 공유한다.
     */
    CursorPage<Schedule> search(UUID userId, ScheduleSearchCriteria criteria, OffsetDateTime anchor, int limit);

    /**
     * {@link #search}와 같은 조건에 커서 이후 조건을 더한다. 비교 방향은 {@code criteria.period()}가
     * 정한 정렬 방향을 따른다. {@code anchor}는 {@code cursor}에 실려 온 첫 페이지 기준 그대로 쓴다.
     *
     * <p>커서는 {@code criteria}를 담지 않는다. 조건이 바뀌면 클라이언트는 커서 없이 다시 시작한다.
     *
     * <p>{@code totalElements}는 비어 있다. 총 개수는 첫 페이지에서 한 번만 세고 클라이언트가 들고
     * 간다 — 페이지를 넘길 때마다 다시 세면 조건이 그대로인데도 같은 값을 위해 매번 한 번씩 더
     * 조회하게 된다.
     */
    CursorPage<Schedule> searchAfterCursor(
            UUID userId, ScheduleSearchCriteria criteria, ScheduleCursor cursor, int limit);

    /**
     * AI가 가리킨 기존 일정의 후보. 조건은 전부 선택이고 없으면 붙지 않는다
     * ({@link ScheduleTargetQuery}).
     *
     * <p>돌려주는 것은 <b>{@code query.anchor()}에 가까운 순으로 최대 {@code limit}건</b>이다.
     * 정렬 기준이 시작 시각이 아니라 앵커와의 거리인 이유는, 조건이 느슨할 때 남길 것을 고르는 일이기
     * 때문이다 — 명령이 가리킨 날에서 먼 일정은 그 명령이 말한 것이 아닐 가능성이 높다.
     *
     * <p><b>반복 계열은 거리를 재지 않고 먼저 남긴다.</b> {@code startAt}이 첫 회차라 오래된 계열일수록
     * 멀어지는데, 계열이 살아 있다면 앵커 날짜에도 회차가 있다.
     *
     * <p><b>읽기 전용 일정({@link com.jaeychoi.omnime.domain.schedule.model.ScheduleSource#IMPORTED})은
     * 후보가 아니다.</b> 변경·취소 제안은 사용자가 수락하면 그 일정을 고치는데, 읽기 전용 일정은 고칠 수
     * 없다. 후보로 내밀면 "그 예약 미뤄 줘"가 네이버 예약을 가리키고, 수락하는 순간 실패한다.
     *
     * <p>기간 조건은 <b>겹침</b>으로 본다. {@code startAt}만 보면 "9/5~9/6 워크샵"이 9/6로 좁힌 범위에서
     * 빠진다.
     */
    List<ScheduleTargetView> findTargetCandidates(UUID userId, ScheduleTargetQuery query);

    /**
     * 일정을 지운다 — 행은 남기고 지움 표시({@code deleted_at}·누가·어떻게)만 한다. 지운 일정은 어느 읽기에도 나오지 않고, 딸린 것
     * (멤버·공유 링크·모임 답·하위 작업…)은 그대로 남아 되살리면 같은 id로 돌아온다
     * ({@link com.jaeychoi.omnime.domain.schedule.deletion.DeletedSchedules}). 기기 캘린더와의 짝은 푼다 — 기기는 사본을 지우고,
     * 되살리면 동기화가 다시 내보낸다.
     *
     * <p>소유권 확인은 호출자 책임이다. 존재를 이미 확인한 id만 넘긴다.
     *
     * <p><b>이미 없는(지운) 행을 지우는 것은 실패가 아니다.</b> 확인과 삭제 사이에 다른 요청이 같은 일정을
     * 지웠다면 부르는 쪽이 바라던 상태는 이미 이루어진 것이다. 끊기는 회선에서 같은 DELETE를 다시
     * 보내는 것이 정상 사용이므로, 여기서 충돌을 만들면 앱은 "지워졌는데 실패했다"를 받는다. 먼저 적힌 표식이 남는다.
     */
    void deleteById(UUID id, ScheduleDeletion deletion);
}
