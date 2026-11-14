package com.jaeychoi.omnime.domain.notification;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

/**
 * 무엇을 알림 <b>한 통</b>으로 볼지.
 *
 * <p>이 값이 같으면 같은 알림이고, {@link PushDeliveryLedger}가 두 번째부터 막는다. 그러니 <b>원장이
 * 막을 수 있는 것은 정확히 이 문자열이 같을 때뿐이다</b> — 키를 만드는 쪽이 흔들리면 원장은 아무것도
 * 하지 못한다.
 *
 * <p>그래서 {@code String}이 아니라 타입이다. 트리거마다 손으로 이어 붙이면 구분자가 밑줄이 되거나
 * 시각이 로컬 시각으로 들어가는데, 둘 다 컴파일되고 둘 다 돌며 다른 점은 <b>같은 알림이 다른 키가
 * 되어 두 번 나가는 것</b>뿐이다.
 *
 * <p>시각은 언제나 초 단위로 자른 UTC다. 마이크로초가 붙어 있는 DB 값과 오프셋이 다른 표현이 같은
 * 순간을 가리키면서도 다른 문자열이 되는 것을 막는다.
 *
 * <p>갈래 접두사를 붙이는 이유는 원장의 키가 사용자당 하나의 이름 공간이기 때문이다. 접두사가 없으면
 * 서로 다른 갈래가 우연히 같은 이름을 만들 때 한쪽이 통째로 막힌다.
 */
public record NotificationKey(String value) {

    private static final String SEPARATOR = ":";

    public NotificationKey {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Notification key must not be blank");
        }
    }

    /**
     * 기기에서 같은 알림을 하나로 덮는 표식 — 이 열쇠의 SHA-256 16진수 64자다.
     *
     * <p>APNs {@code apns-collapse-id}는 64바이트까지라 열쇠를 그대로 실을 수 없다(근무표 열쇠는 100자를 넘는다). 해시는 길이가
     * 늘 64자이고, 같은 열쇠면 어느 서버에서 만들어도 같은 값이다 — 다시 보낸 알림이 앞의 것을 덮으려면 그래야 한다. 열쇠에 든 id가
     * 기기 쪽 헤더로 드러나지 않는 것도 덤이다.
     */
    public String collapseId() {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required of every JVM", impossible);
        }
    }

    /**
     * 일정 알림 한 통.
     *
     * <p>{@code occurrenceAt}은 그 회차가 <b>시작하는</b> 시각이다. 울리는 시각이 아니라 시작 시각인
     * 이유는 미리 알림이 여럿일 때 같은 회차를 가리켜야 하기 때문이고, 몇 분 전인지는 뒤에 따로 붙는다.
     *
     * <p>회차가 키에 들어가야 매일 반복하는 일정의 내일 것이 정상적으로 나간다. 분이 들어가야 "1시간
     * 전"을 보낸 뒤 "10분 전"이 막히지 않는다.
     */
    public static NotificationKey eventReminder(UUID scheduleId, Instant occurrenceAt, int minutesBefore) {
        return new NotificationKey(join(
                NotificationCategory.EVENT_REMINDER,
                scheduleId.toString(),
                utcSeconds(occurrenceAt),
                Integer.toString(minutesBefore)));
    }

    /**
     * 보관함 요청을 다시 보낼 수 있게 됐다는 소식 한 통.
     *
     * <p><b>한도 구간이 단위다.</b> 사람에게 한 통이고, 보관함에 몇 건이 들어 있든 한 통이다 —
     * 붙잡힌 요청마다 울리면 안내가 아니라 소음이 된다.
     *
     * <p>구간 시작 시각이 키에 들어가야 다음 달 것이 정상적으로 나간다. 사람마다 구간이 다를 수
     * 있다는 것도 이 값 하나로 따라온다.
     */
    /**
     * 함께하는 챌린지 한 회차의 한 가지 소식. {@code what}은 {@code checked:<체크한 사람>}·{@code completed}·{@code waiting}
     * 이다 — 체크를 풀었다 다시 해도 같은 사람의 "했어요"는 한 번이다.
     */
    public static NotificationKey sharedChallenge(UUID scheduleId, LocalDate occurredOn, String what) {
        return new NotificationKey(
                join(NotificationCategory.SHARED_CHALLENGE, scheduleId.toString(), occurredOn.toString(), what));
    }

    public static NotificationKey heldRequestAvailable(Instant periodStartsAt) {
        return new NotificationKey(join(NotificationCategory.HELD_REQUEST, utcSeconds(periodStartsAt)));
    }

    /**
     * 해석 잡 하나의 결과 한 통.
     *
     * <p><b>잡이 단위다.</b> 한 번의 해석에서 제안이 여럿 나와도 사용자가 받을 소식은 "결과가 나왔다"
     * 하나다. 제안마다 키를 만들면 사진 한 장에서 일정 셋을 찾은 날 알림이 세 번 울린다.
     *
     * <p>갈래를 함께 받는 이유는 같은 모양의 소식이 출처에 따라 두 갈래로 갈라지기 때문이다 — 연동에서
     * 흘러들어온 것과 사용자가 직접 보낸 것은 사용자가 따로 끌 수 있는 서로 다른 알림이다.
     */
    public static NotificationKey interpretationResult(NotificationCategory category, UUID jobId) {
        return new NotificationKey(join(category, jobId.toString()));
    }

    /**
     * 광고성 푸시 캠페인 한 번의 한 통. <b>캠페인이 단위다</b> — 같은 캠페인은 한 사람에게 한 번이고, 다음 캠페인은
     * 다시 나간다. 보내던 서버가 죽어 다른 서버가 같은 사람을 다시 가져가도 여기서 막힌다.
     */
    public static NotificationKey marketingCampaign(UUID campaignId) {
        return new NotificationKey(join(NotificationCategory.MARKETING, campaignId.toString()));
    }

    /**
     * 모임 가입 신청 하나의 한 가지 소식. {@code what}은 {@code requested}·{@code approved}·{@code declined}다. <b>신청이
     * 단위다</b> — 거절된 뒤 새 초대로 다시 신청하면 새 신청이라 다시 나간다.
     */
    public static NotificationKey teamJoinRequest(UUID requestId, String what) {
        return new NotificationKey(join(NotificationCategory.TEAM, "request", requestId.toString(), what));
    }

    /**
     * 모임 하나에 일어난 한 가지 일의 한 통. {@code what}은 {@code member_joined}·{@code member_removed}·{@code
     * owner_changed}·{@code deleted}·{@code restored}·{@code restore_excluded}·{@code ending}이다.
     *
     * <p>{@code at}은 그 일이 일어난 시각이고, 곧 끝남 알림만 <b>끝나는 시각</b>이다. 시각이 들어가야 내보내졌다 새 초대로 다시
     * 들어와 또 내보내진 사람에게 두 번째 알림이 나가고, 끝나는 날을 바꾸면 곧 끝남 알림이 다시 나간다.
     */
    public static NotificationKey team(UUID teamId, String what, Instant at) {
        return new NotificationKey(join(NotificationCategory.TEAM, teamId.toString(), what, utcSeconds(at)));
    }

    /**
     * 모임 일정 하나에 일어난 한 가지 일의 한 통. {@code what}은 그 일과 그것을 하나로 가르는 값(응답 줄 id·사람 id)이다 — 예:
     * {@code requested:<요청 id>}, {@code deleted}. 같은 응답 줄이 다시 열릴 수 있는 일(다시 낸 신청)은 시각을 붙인 쪽을 쓴다.
     */
    public static NotificationKey teamSchedule(UUID scheduleId, String what) {
        return new NotificationKey(join(NotificationCategory.TEAM, "schedule", scheduleId.toString(), what));
    }

    /**
     * 모임 일정 시간 투표 하나의 한 가지 소식 한 통. {@code what}은 그 일이다 — 예: {@code asked}. 받는 사람마다 장부가 따로라 받는
     * 사람은 키에 넣지 않는다 — 같은 사람에게 같은 투표의 같은 일은 한 번만 간다.
     */
    public static NotificationKey teamTimePoll(UUID pollId, String what) {
        return new NotificationKey(join(NotificationCategory.TEAM, "time_poll", pollId.toString(), what));
    }

    /** {@link #teamTimePoll(UUID, String)}에 그 일이 일어난 시각을 붙인다 — 다시 알리기처럼 하루 한 번 되풀이되는 일. */
    public static NotificationKey teamTimePoll(UUID pollId, String what, Instant at) {
        return teamTimePoll(pollId, what + SEPARATOR + utcSeconds(at));
    }

    /** {@link #teamSchedule(UUID, String)}에 그 일이 일어난 시각을 붙인다 — 같은 사람이 나갔다 다시 들어와 또 나가면 다시 나간다. */
    public static NotificationKey teamSchedule(UUID scheduleId, String what, Instant at) {
        return teamSchedule(scheduleId, what + SEPARATOR + utcSeconds(at));
    }

    /**
     * 모임 일정의 날짜·시간이 바뀐 소식 한 통. <b>바뀐 뒤 시각이 단위다</b> — 짧게 여러 번 고쳐 같은 값으로 돌아오면 다시 보내지 않고, 다른
     * 값이 되면 다시 보낸다. 받는 사람마다 장부가 따로라 받는 사람은 키에 넣지 않는다.
     *
     * @param occurrenceDate 회차 하나를 고쳤으면 그 원래 날짜, 계열이면 비어 있다
     * @param endAt 끝이 없으면 비어 있다
     */
    public static NotificationKey teamScheduleTime(
            UUID scheduleId, String what, LocalDate occurrenceDate, Instant startAt, Instant endAt) {
        return new NotificationKey(join(
                NotificationCategory.TEAM,
                "schedule",
                scheduleId.toString(),
                what,
                occurrenceDate == null ? "series" : occurrenceDate.toString(),
                utcSeconds(startAt),
                endAt == null ? "-" : utcSeconds(endAt)));
    }

    /**
     * 신고 하나를 처리했다는 소식 한 통. <b>신고가 단위다</b> — 같은 신고는 다시 처리되지 않으므로 한 번뿐이고, 같은 사람이 나중에 다시
     * 신고해 또 처리되면 새 신고라 다시 간다.
     */
    /**
     * 근무표 한 revision이 한 사람에게 알리는 한 통 — {@code team:roster:{근무표}:rev:{revision}:{사람}}(근무표 서버 설계 6절). 게시 한 번에
     * 한 사람에게 한 통이고, 멤버를 빼며 알린 것과 그 revision을 게시하며 알릴 것이 같은 열쇠라 두 번 가지 않는다.
     */
    public static NotificationKey roster(UUID rosterId, int revision, UUID userId) {
        return new NotificationKey(join(
                NotificationCategory.TEAM,
                "roster",
                rosterId.toString(),
                "rev",
                Integer.toString(revision),
                userId.toString()));
    }

    /**
     * 근무표에서 빠졌다는 한 통 — {@code team:roster:{근무표}:rev:{revision}:removed:{사람}}. 같은 revision의 "근무표가 올라왔어요"와 열쇠가
     * 갈려야, 빠졌다가 다시 들어온 사람이 그 revision의 게시 알림을 받는다.
     */
    public static NotificationKey rosterRemoved(UUID rosterId, int revision, UUID userId) {
        return new NotificationKey(join(
                NotificationCategory.TEAM,
                "roster",
                rosterId.toString(),
                "rev",
                Integer.toString(revision),
                "removed",
                userId.toString()));
    }

    /** 근무할 멤버가 모임을 떠나 빈 근무가 생겼다는, 모임장에게 가는 한 통 — {@code team:roster:{근무표}:left:{사람}}. */
    public static NotificationKey rosterMemberLeft(UUID rosterId, UUID userId) {
        return new NotificationKey(
                join(NotificationCategory.TEAM, "roster", rosterId.toString(), "left", userId.toString()));
    }

    /**
     * 임시 멤버를 회원으로 전환해 그 회원의 근무가 생겼다는 한 통 — {@code team:roster:{근무표}:converted:{근무 멤버}}(임시 멤버 서버 3). 근무 멤버
     * 하나는 한 번만 전환되므로 한 번뿐이다 — 같은 요청을 다시 보내도, 커밋 뒤 일이 두 번 돌아도 여기서 막힌다.
     */
    public static NotificationKey rosterConverted(UUID rosterId, UUID memberId) {
        return rosterPart(rosterId, "converted", memberId.toString());
    }

    /** 근무표 신청을 받기 시작했다는 한 통 — {@code team:roster:{근무표}:requests-open:{사람}}. 신청은 한 근무표에 한 번 열린다. */
    public static NotificationKey rosterRequestsOpened(UUID rosterId, UUID userId) {
        return rosterPart(rosterId, "requests-open", userId.toString());
    }

    /**
     * 근무표 신청이 내일 마감된다는 한 통 — {@code team:roster:{근무표}:requests-due:{마감 UTC 초}:{사람}}. 마감 하나에 한 사람 한 번이다 —
     * 모임장이 마감을 옮기면 새 마감의 알림은 갈 수 있고, 같은 마감으로 두 번은 가지 않는다.
     */
    public static NotificationKey rosterRequestsDue(UUID rosterId, Instant deadline, UUID userId) {
        return rosterPart(rosterId, "requests-due", utcSeconds(deadline), userId.toString());
    }

    /**
     * 받는 중에 모임장이 신청 마감을 옮겼다는 한 통 — {@code team:roster:{근무표}:requests-deadline:{새 마감 UTC 초}:{바꾼 시각 UTC
     * 마이크로초}:{사람}}. <b>바꾸기 한 번에 한 사람 한 번</b>이다 — 같은 바꾸기를 두 번 배달하지 않게(다시 시도·두 번 커밋) 막을 뿐, 같은 값에
     * 닿은 다른 바꾸기(A→B→C→B의 두 번째 B)는 막지 않는다. 바꾼 시각은 근무표 행을 잠근 채 적는 {@code updated_at}이라 바꾸기마다 다르고, 한
     * 바꾸기 안에서는 늘 같다. 새 마감은 읽기 쉽게 함께 싣는다.
     */
    public static NotificationKey rosterRequestsDeadlineChanged(
            UUID rosterId, Instant deadline, Instant changedAt, UUID userId) {
        return rosterPart(
                rosterId,
                "requests-deadline",
                utcSeconds(deadline),
                DateTimeFormatter.ISO_INSTANT.format(changedAt.truncatedTo(ChronoUnit.MICROS)),
                userId.toString());
    }

    /**
     * 모임장의 "다시 알리기" 한 통 — {@code team:roster:{근무표}:requests-remind:{yyyy-MM-dd}:{사람}}. 한 사람에게 하루(근무표 시간대의
     * 날) 한 번이다.
     */
    public static NotificationKey rosterRequestsReminded(UUID rosterId, LocalDate day, UUID userId) {
        return rosterPart(rosterId, "requests-remind", day.toString(), userId.toString());
    }

    /**
     * 근무표 계산 하나가 끝났다는, 모임장에게 가는 한 통 — {@code team:roster:{근무표}:run:{계산}}(설계 6절). 계산 하나에 한 번이다 — "다른 대안
     * 5개 더 보기"는 새 계산이라 새 열쇠다.
     */
    public static NotificationKey rosterRun(UUID rosterId, UUID runId) {
        return rosterPart(rosterId, "run", runId.toString());
    }

    /** 물어보기 한 통 — {@code team:roster:{근무표}:ask:{물어보기}}. 같은 칸에 대기 중인 물어보기는 하나라 한 번이다. */
    public static NotificationKey rosterAsk(UUID rosterId, UUID askId) {
        return rosterPart(rosterId, "ask", askId.toString());
    }

    /**
     * 물어보기 답이 왔다는, 모임장에게 가는 한 통 — {@code team:roster:{근무표}:ask:{물어보기}:{accepted|declined}}. 답은 한 번뿐이다.
     */
    public static NotificationKey rosterAskAnswered(UUID rosterId, UUID askId, String answer) {
        return rosterPart(rosterId, "ask", askId.toString(), answer);
    }

    /**
     * 근무 바꾸기 요청 하나의 한 가지 소식이 한 사람에게 가는 한 통 — {@code team:roster-swap:{요청}:{event}:{사람}}(근무 바꾸기 서버 설계 6절).
     * {@code event}는 request · invite · accepted · taken · approval · applied · draft-kept · declined · rejected · cancelled ·
     * expired · stale · owner-alert다. 요청의 상태는 한 번만 바뀌므로 소식마다 한 사람에게 한 번이다.
     */
    public static NotificationKey rosterSwap(UUID swapId, String event, UUID userId) {
        return new NotificationKey(
                join(NotificationCategory.TEAM, "roster-swap", swapId.toString(), event, userId.toString()));
    }

    /**
     * 대신할 사람 찾기에 물을 사람이 없어 요청 없이 모임장에게 알린 한 통 — {@code
     * team:roster-swap-call:{근무표}:{요청한 사람}:{yyyy-MM-dd}:{근무}}. 한 사람의 한 근무에 한 번이다.
     */
    public static NotificationKey rosterSwapCall(UUID rosterId, UUID requesterId, LocalDate date, String shiftId) {
        return new NotificationKey(join(
                NotificationCategory.TEAM,
                "roster-swap-call",
                rosterId.toString(),
                requesterId.toString(),
                date.toString(),
                shiftId));
    }

    /**
     * 근무 종료 알림 "연장 근무를 했나요?" 한 통 — {@code shift_overtime_ask:{근무 일정}}(연장 기획 Q1). <b>근무마다 한 번</b>이다. 받는 사람마다
     * 장부가 따로이고 근무 일정 하나에는 물을 사람이 한 명(주인)이라 사람은 열쇠에 넣지 않는다. 근무 종료 알림 상태({@code
     * shift_overtime_asks})가 첫 겹이고 이 열쇠가 둘째 겹이다.
     */
    public static NotificationKey shiftOvertimeAsk(UUID scheduleId) {
        return new NotificationKey(join(NotificationCategory.SHIFT_OVERTIME_ASK, scheduleId.toString()));
    }

    /**
     * 근무표가 근무를 바꿔 남긴 연장을 지웠다는 한 통 — {@code team:shift-overtime-dropped:{근무 일정}:{사람}}(#533 설계 메모 1). 근무 일정 하나의
     * 연장은 한 번만 지워진다(지운 일정은 되살리지 않는다) — 같은 근무를 두 번 지우는 길이 겹쳐도 한 번이다.
     */
    public static NotificationKey shiftOvertimeDropped(UUID scheduleId, UUID userId) {
        return new NotificationKey(
                join(NotificationCategory.TEAM, "shift-overtime-dropped", scheduleId.toString(), userId.toString()));
    }

    private static NotificationKey rosterPart(UUID rosterId, String... parts) {
        String[] all = new String[parts.length + 2];
        all[0] = "roster";
        all[1] = rosterId.toString();
        System.arraycopy(parts, 0, all, 2, parts.length);
        return new NotificationKey(join(NotificationCategory.TEAM, all));
    }

    public static NotificationKey reportResolved(UUID reportId) {
        return new NotificationKey(join(NotificationCategory.MODERATION, "report", reportId.toString(), "resolved"));
    }

    /**
     * 문의 하나에 답이 왔다는 소식 한 통. <b>문의가 단위다</b> — 문의 하나에는 답이 한 번만 달리므로(다시 답하기는 409) 한 번뿐이다. 답하기를
     * 두 번 눌러도, 커밋 뒤 일이 두 번 돌아도 여기서 막힌다.
     */
    public static NotificationKey inquiryAnswered(UUID inquiryId) {
        return new NotificationKey(join(NotificationCategory.MODERATION, "inquiry", inquiryId.toString(), "answered"));
    }

    /**
     * 문의·신고 건 하나의 중간 안내 한 통. 건마다 몇 번째 안내인지가 단위다 — 같은 안내를 두 번 보내지 않고, 다음 안내는 막지 않는다.
     */
    public static NotificationKey supportProgress(UUID caseId, int ordinal) {
        return new NotificationKey(join(
                NotificationCategory.MODERATION, "support", caseId.toString(), "progress", Integer.toString(ordinal)));
    }

    /**
     * 갈래 접두사를 붙이는 자리는 여기 하나다. 팩터리마다 이어 붙이면 어느 하나에서 접두사가 빠져도
     * 컴파일은 그대로 된다.
     *
     * <p>소문자로 내릴 때 {@link Locale#ROOT}를 명시하는 이유는 갈래 이름에 {@code I}가 들어 있기
     * 때문이다. 터키어 로케일에서는 그것이 {@code ı}로 내려가 <b>같은 알림이 서버 로케일에 따라
     * 다른 키가 된다.</b>
     */
    private static String join(NotificationCategory category, String... parts) {
        return category.name().toLowerCase(Locale.ROOT) + SEPARATOR + String.join(SEPARATOR, parts);
    }

    private static String utcSeconds(Instant moment) {
        return DateTimeFormatter.ISO_INSTANT.format(moment.truncatedTo(ChronoUnit.SECONDS));
    }
}
