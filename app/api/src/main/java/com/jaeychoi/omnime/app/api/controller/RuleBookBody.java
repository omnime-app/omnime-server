package com.jaeychoi.omnime.app.api.controller;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.Demand;
import com.jaeychoi.omnime.domain.roster.rules.HolidayMode;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.PairKind;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.rules.SwapRules;

/**
 * 근무 규칙 덩어리의 HTTP 모양 — 근무 규칙(틀)과 근무표(복사해 든 규칙)가 같이 쓴다. 형 검사는 도메인({@link RuleBook})이 한다.
 *
 * <p>조건 종류는 글로 받는다 — 모르는 종류를 Jackson이 아니라 도메인이 {@code ROSTER_RULES_UNKNOWN_CONDITION}으로 막게.
 *
 * @param version 덩어리의 판. 응답에만 의미가 있고 요청에서는 보지 않는다(늘 지금 판으로 만든다)
 * @param holidayMode 비면 주말과 같게
 * @param conditions 비면({@code null}) 기본 조건을 모두 켠 채 시작한다. 빈 목록이면 모두 끈 것이다
 * @param swap 근무 바꾸기 묶음. 비면 기본값(켬·모임장 승인 켬·24시간 전까지)
 */
public record RuleBookBody(
        Integer version,
        List<PositionBody> positions,
        List<ShiftBody> shifts,
        List<DemandBody> demand,
        HolidayMode holidayMode,
        List<ConditionBody> conditions,
        List<PairBody> pairs,
        SwapBody swap) {

    /** @param id 근무 규칙 안의 열쇠(영문·숫자·-·_ 1~40자). 앱이 정한다 */
    public record PositionBody(String id, String name, String shortName) {}

    /**
     * @param start {@code HH:mm} 또는 {@code HH:mm:ss}(응답은 {@code HH:mm:ss}, 다른 시각 칸과 같다). 초는 버린다
     * @param end 시작보다 이르면 다음 날 끝난다
     * @param breakMinutes 비면 0
     * @param night 비면 시각으로 정한다(22~06시와 3시간 이상 겹치면 야간)
     */
    public record ShiftBody(
            String id,
            String name,
            String code,
            LocalTime start,
            LocalTime end,
            Integer breakMinutes,
            Boolean night,
            String color) {}

    /** @param positionId 포지션 없는 근무 규칙이면 비운다 */
    public record DemandBody(String shiftId, String positionId, int weekday, int weekend) {}

    /**
     * @param type 조건 종류(예: {@code WEEKLY_MAX_DAYS}). 모르는 종류는 400
     * @param value 일·시간. 값이 없는 조건은 비운다. {@code MAX_UNAVAILABLE}은 비면 기간의 절반
     * @param hard 반드시(true)/되도록(false). 비면 그 종류의 기본
     */
    public record ConditionBody(String type, Integer value, Boolean hard) {}

    /**
     * 짝 하나. 근무 규칙(틀)이면 사람은 회원 번호이고 아래 근무표 칸은 비어 있다. 근무표가 든 짝이면 사람은 응답의 {@code userId}(회원 멤버면 회원
     * 번호, 임시 멤버면 근무 멤버 번호)이고 근무 멤버 번호·임시 멤버 여부가 함께 실린다.
     *
     * @param first 함께 근무면 이 사람이 근무하는 날 {@code second}도 같은 근무에 넣는다
     * @param hard 비면 반드시
     * @param firstMemberId 근무표의 짝일 때 {@code first}의 근무 멤버 번호. 요청에서는 보지 않는다
     * @param firstGuest 근무표의 짝일 때 {@code first}가 임시 멤버인가 — 임시 멤버가 든 짝은 이 근무표에만 있다("이 근무표에만")
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PairBody(
            PairKind kind,
            UUID first,
            UUID second,
            LocalDate from,
            LocalDate to,
            Boolean hard,
            UUID firstMemberId,
            UUID secondMemberId,
            Boolean firstGuest,
            Boolean secondGuest) {

        /** 근무 규칙(틀)의 짝 — 근무표 칸 없이. */
        public PairBody(PairKind kind, UUID first, UUID second, LocalDate from, LocalDate to, Boolean hard) {
            this(kind, first, second, from, to, hard, null, null, null, null);
        }
    }

    /**
     * 근무 바꾸기 묶음(화면 6절). 비운 칸은 기본값이다.
     *
     * @param enabled 멤버끼리 근무 바꾸기. 비면 켬
     * @param ownerApproval 모임장 승인. 비면 켬 — 끄면 상대가 수락하는 순간 바뀐다
     * @param lockHours 근무 시작 몇 시간 전까지 바꿀 수 있나(0~168). 비면 24
     */
    public record SwapBody(Boolean enabled, Boolean ownerApproval, Integer lockHours) {

        SwapRules toDomain() {
            SwapRules base = SwapRules.DEFAULT;
            return new SwapRules(
                    enabled == null ? base.enabled() : enabled,
                    ownerApproval == null ? base.ownerApproval() : ownerApproval,
                    lockHours == null ? base.lockHours() : lockHours);
        }

        static SwapBody from(SwapRules swap) {
            return new SwapBody(swap.enabled(), swap.ownerApproval(), swap.lockHours());
        }
    }

    RuleBook toDomain() {
        return RuleBook.of(
                positions == null
                        ? null
                        : positions.stream()
                                .map(position -> new Position(position.id(), position.name(), position.shortName()))
                                .toList(),
                shifts == null
                        ? null
                        : shifts.stream()
                                .map(shift -> ShiftType.of(
                                        shift.id(),
                                        shift.name(),
                                        shift.code(),
                                        shift.start(),
                                        shift.end(),
                                        shift.breakMinutes() == null ? 0 : shift.breakMinutes(),
                                        shift.night(),
                                        shift.color()))
                                .toList(),
                demand == null
                        ? null
                        : demand.stream()
                                .map(cell ->
                                        new Demand(cell.shiftId(), cell.positionId(), cell.weekday(), cell.weekend()))
                                .toList(),
                holidayMode,
                conditions == null
                        ? null
                        : conditions.stream().map(RuleBookBody::condition).toList(),
                pairs == null
                        ? null
                        : pairs.stream()
                                .map(pair -> new Pair(
                                        pair.kind(),
                                        pair.first(),
                                        pair.second(),
                                        pair.from(),
                                        pair.to(),
                                        pair.hard() == null || pair.hard()))
                                .toList(),
                swap == null ? null : swap.toDomain());
    }

    private static Condition condition(ConditionBody body) {
        ConditionType type = ConditionType.parse(body.type());
        boolean hard = body.hard() != null ? body.hard() : type.hardness() != ConditionType.Hardness.SOFT_ONLY;
        return new Condition(type, body.value(), hard);
    }

    /**
     * 근무할 멤버가 보는 규칙 — 표를 그리는 포지션·근무 시간대·필요 인원과 근무 바꾸기 묶음(근무 상세의 "근무 바꾸기" 줄·마감·승인 문구)만. 근무
     * 조건과 짝은 모임장의 일이라 비운다.
     */
    RuleBookBody forMembers() {
        return new RuleBookBody(version, positions, shifts, demand, holidayMode, List.of(), List.of(), swap);
    }

    /** 근무 규칙(틀)의 덩어리 — 짝의 사람은 회원 번호 그대로다. */
    static RuleBookBody from(RuleBook book) {
        return from(book, MemberAccounts.NONE, false);
    }

    /**
     * 근무표가 든 덩어리 — 근무표의 짝은 근무 멤버 번호로 들므로 다른 사람 칸처럼 응답의 {@code userId}(회원 멤버면 회원 번호)로 옮긴다.
     *
     * @param accounts 근무표의 근무 멤버 번호 → 회원 번호. 근무 규칙(틀)이면 {@link MemberAccounts#NONE}(그대로)
     */
    static RuleBookBody from(RuleBook book, MemberAccounts accounts) {
        return from(book, accounts, true);
    }

    private static PairBody pairOf(Pair pair, MemberAccounts accounts, boolean roster) {
        if (!roster) {
            return new PairBody(pair.kind(), pair.first(), pair.second(), pair.from(), pair.to(), pair.hard());
        }
        UUID first = accounts.userIdOf(pair.first());
        UUID second = accounts.userIdOf(pair.second());
        return new PairBody(
                pair.kind(),
                first,
                second,
                pair.from(),
                pair.to(),
                pair.hard(),
                pair.first(),
                pair.second(),
                accounts.isGuest(first),
                accounts.isGuest(second));
    }

    private static RuleBookBody from(RuleBook book, MemberAccounts accounts, boolean roster) {
        return new RuleBookBody(
                book.version(),
                book.positions().stream()
                        .map(position -> new PositionBody(position.id(), position.name(), position.shortName()))
                        .toList(),
                book.shifts().stream()
                        .map(shift -> new ShiftBody(
                                shift.id(),
                                shift.name(),
                                shift.code(),
                                shift.start(),
                                shift.end(),
                                shift.breakMinutes(),
                                shift.night(),
                                shift.color()))
                        .toList(),
                book.demand().stream()
                        .map(cell -> new DemandBody(cell.shiftId(), cell.positionId(), cell.weekday(), cell.weekend()))
                        .toList(),
                book.holidayMode(),
                book.conditions().stream()
                        .map(condition ->
                                new ConditionBody(condition.type().name(), condition.value(), condition.hard()))
                        .toList(),
                book.pairs().stream()
                        .map(pair -> pairOf(pair, accounts, roster))
                        .toList(),
                SwapBody.from(book.swap()));
    }
}
