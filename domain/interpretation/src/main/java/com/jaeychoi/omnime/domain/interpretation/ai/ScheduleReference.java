package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

/**
 * 변경·취소가 가리키는 <b>기존 일정을 찾는 조건</b>. 바뀌기 전의 사실만 담는다.
 *
 * <p><b>이 타입이 존재하는 이유는 목적지가 여기 들어올 수 없게 하기 위해서다.</b> 예전에는 대상 시각과
 * 새 시각이 같은 평면에 있어서, 대상 시각이 비면 새 시각이 그 자리를 대신했다 — 그러면 대상 찾기가
 * <b>그 일정이 있을 리 없는 목적지를 뒤진다.</b> 주석으로 막아 두었는데도 되풀이됐으므로 타입으로
 * 가른다. 바뀐 뒤의 값은 {@link InterpretedChanges}에 있고 그쪽은 이 조회에 들어가지 않는다.
 *
 * <p><b>필수 조건이 하나도 없다.</b> 입력이 말해 주지 않은 것은 모델도 채우지 못한다 — "발표 준비 자료
 * 일주일 미뤄줘"에는 그 일정이 언제인지가 없다. 조건을 요구하면 그런 요청이 통째로 죽으므로, 조회는
 * 있는 것만 붙인다. 대신 아무것도 없는 {@link ReferenceScope#ALL}은 "내 일정 전부"라서 성립시키지
 * 않는다({@link #describesTarget()}).
 *
 * @param scope 몇 건을 가리키는지
 * @param query 대상을 가리키는 말. 임베딩 질의로 들어간다. <b>바꿀 내용은 여기 넣지 않는다</b> —
 *     "회의 3시로"의 query는 "회의"뿐이다
 * @param from 대상이 있는 기간의 시작. 반개구간 {@code [from, to)}의 왼쪽
 * @param to 그 기간의 끝
 * @param location 장소로 대상을 가리킬 때만. 점수가 아니라 필터다
 * @param allDay 종일 여부로 좁힐 때만. 위와 같이 필터다
 * @param recent 이름도 날짜도 없이 "그거·방금 만든 일정"으로 가리켰다(3-6). 어느 일정인지는 서버가 최근 기록에서
 *     고른다 — 다른 일정의 제목을 모델에게 보내지 않는다. 이름이나 날짜가 함께 오면 그쪽이 이긴다({@link
 *     #pointsAtRecent()})
 * @param occurrenceScope 반복 일정이면 이번 회차만인지 전부인지(3-7). 말하지 않았으면 비어 있다
 * @param scheduleId <b>서버가 정해 둔 대상</b>. 있으면 찾지 않고 그 일정 하나다(쓸 수 있는지는 확인한다). 사용자가 일정을 열어
 *     놓고 부른 분석이 그렇고, 앞 대화 번호(EARLIER)로 가리킨 말도 같은 길을 쓴다. <b>모델의 답에서는 절대 오지 않는다</b> —
 *     JSON으로 읽지 않으므로({@link JsonIgnore}) 모델이 적어 보내도 남의 일정을 가리키게 할 수 없다
 */
public record ScheduleReference(
        ReferenceScope scope,
        String query,
        OffsetDateTime from,
        OffsetDateTime to,
        String location,
        Boolean allDay,
        @JsonDeserialize(using = LenientFields.Flag.class) Boolean recent,
        @JsonDeserialize(using = LenientFields.Scope.class) OccurrenceScope occurrenceScope,
        @JsonIgnore UUID scheduleId) {

    public ScheduleReference {
        scope = scope == null ? ReferenceScope.ONE : scope;
        query = blankToNull(query);
        location = blankToNull(location);
        // 이름을 말했으면 "그거"가 아니다. 모델이 둘을 함께 채우기도 한다("치과를 스케일링으로…" → query와 recent,
        // 실측 2026-09-24). 찾는 쪽은 이름을 먼저 보지만, 저장된 조건에 둘이 함께 남지 않게 여기서 끊는다.
        recent = Boolean.TRUE.equals(recent) && query == null ? Boolean.TRUE : null;
        // **이름은 있고 기간이 없는 "전부"는 한 건으로 읽는다.** 범위 없는 전부는 "내 일정 전부"라 성립하지 않아
        // 제안이 통째로 죽는데, 모델은 이름 속의 "주간"·"매주"를 전부로 읽기도 한다("주간 회의 30분 뒤로" →
        // ALL, 실측 2026-09-24). 이름으로 찾아 여럿이면 고르게 하는 편이 막다른 길보다 낫다.
        if (scope == ReferenceScope.ALL && from == null && to == null && query != null) {
            scope = ReferenceScope.ONE;
        }
    }

    /** 정해 둔 대상이 없는 조건 — 모델이 읽어 낸 말로 찾는다. */
    public ScheduleReference(
            ReferenceScope scope,
            String query,
            OffsetDateTime from,
            OffsetDateTime to,
            String location,
            Boolean allDay,
            Boolean recent,
            OccurrenceScope occurrenceScope) {
        this(scope, query, from, to, location, allDay, recent, occurrenceScope, null);
    }

    /**
     * 서버가 정해 둔 일정 하나를 가리키는 조건. 찾을 말도 기간도 없다 — 대상 찾기는 이 일정을 이 사람이 고칠 수 있는지만
     * 본다.
     */
    public static ScheduleReference fixed(UUID scheduleId) {
        return new ScheduleReference(ReferenceScope.ONE, null, null, null, null, null, null, null, scheduleId);
    }

    /**
     * 이 조건의 회차 범위({@code occurrenceScope})는 지닌 채 서버가 정한 일정 하나로 못 박은 조건. 앞 턴 번호(EARLIER)로 가리킨 말이
     * 쓴다 — "2번 이번만 11시로"의 "이번만"은 번호가 가리킨 일정에도 그대로다.
     */
    public ScheduleReference fixedTo(UUID pointed) {
        return new ScheduleReference(ReferenceScope.ONE, null, null, null, null, null, null, occurrenceScope, pointed);
    }

    /**
     * 대상을 가리키지 못하는 조건이면 "최근 일정"으로 바꾼 사본, 가리키면 그대로. 앞 턴 번호를 풀지 못했는데 이름·때도 없을 때 쓴다 —
     * 번호 없는 "그거"와 같은 길이다.
     */
    public ScheduleReference orRecent() {
        if (describesTarget()) {
            return this;
        }
        return new ScheduleReference(ReferenceScope.ONE, null, null, null, location, allDay, true, occurrenceScope);
    }

    /** 서버가 대상을 정해 두었는가. 그렇다면 찾지 않는다. */
    public boolean isFixed() {
        return scheduleId != null;
    }

    /** "최근 일정"·회차 범위 칸이 생기기 전의 모양. */
    public ScheduleReference(
            ReferenceScope scope,
            String query,
            OffsetDateTime from,
            OffsetDateTime to,
            String location,
            Boolean allDay) {
        this(scope, query, from, to, location, allDay, null, null);
    }

    /**
     * 최근 일정으로 찾을지. 모델이 {@code recent}를 세웠고 <b>이름도 날짜도 없을 때만</b>이다 — 이름이나 날짜가
     * 있으면 그것이 더 굳은 단서라 평소대로 찾는다("방금 만든 회의 취소"는 "회의"로 찾는다).
     */
    public boolean pointsAtRecent() {
        return Boolean.TRUE.equals(recent) && query == null && !hasRange();
    }

    /**
     * 이 조건으로 대상을 찾아볼 수 있는지. <b>DB에 닿기 전에 판정한다</b> — 못 쓰는 조건으로 조회하면
     * 비용만 쓰고 같은 답에 이른다.
     *
     * <p>가르는 기준은 <b>범위 없는 전부</b> 하나뿐이다. 그것은 "내 일정 전부"라서 어느 것 하나를
     * 가리키지 못한다. 나머지는 전부 통과시킨다 — 검색어 없는 {@link ReferenceScope#ONE}조차도,
     * 범위 안에 일정이 하나뿐이면 그것이 답이기 때문이다("내일 일정 미뤄줘"). 하나인지 여럿인지는
     * 조회해 봐야 알 수 있으므로 여기서 버리지 않는다.
     */
    public boolean describesTarget() {
        if (isFixed() || pointsAtRecent()) {
            return true;
        }
        if (hasRange()) {
            return true;
        }
        return scope == ReferenceScope.ONE && query != null;
    }

    public boolean hasRange() {
        return from != null || to != null;
    }

    /**
     * 기간을 앞뒤로 {@code days}일씩 넓힌 조건. 말한 기간 안에 아무것도 없을 때 한 번 더 보는 데 쓴다 — "내일 발표
     * 준비"라고 했는데 실제로는 모레인 경우다. 말하지 않은 쪽 끝은 그대로 비워 둔다.
     */
    public ScheduleReference widened(int days) {
        return new ScheduleReference(
                scope,
                query,
                from == null ? null : from.minusDays(days),
                to == null ? null : to.plusDays(days),
                location,
                allDay,
                recent,
                occurrenceScope,
                scheduleId);
    }

    /**
     * 후보가 상한을 넘을 때 무엇을 남길지 정하는 기준점 — <b>그 명령이 가리킨 날</b>이다. 범위를 말했으면
     * 그 범위가, 말하지 않았으면 명령을 내린 시각이 그 날이다.
     */
    public OffsetDateTime anchor(OffsetDateTime now) {
        if (from != null) {
            return from;
        }
        return to != null ? to : now;
    }

    /**
     * 종일 필터. 입력이 말해 주지 않았어도 <b>바꾸려는 값에서 역산할 수 있다</b> — "종일로 바꿔줘"는
     * 대상이 지금 종일이 <i>아니라는</i> 뜻이다. 말해 준 쪽이 언제나 이긴다.
     */
    public Boolean allDayFilter(InterpretedChanges changes) {
        if (allDay != null) {
            return allDay;
        }
        if (changes == null || changes.allDay() == null) {
            return null;
        }
        return !changes.allDay();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
