package com.jaeychoi.omnime.domain.admin.registration;

/**
 * 보낸 방식({@code source}) 하나의 요청 결과와 캘린더 등록. 전부 서버 기록이다.
 *
 * <p><b>보낸 방식</b>은 요청 한 건을 다음 순서로 가른다 — {@code messenger}(연동한 방에서 사람이 누르지 않고 들어온 것:
 * 연동 연결이 있거나 출처가 사용자가 보낼 수 있는 값이 아니다) → {@code analysis}(일정의 "AI 분석") → {@code memo}(메모장 메모를 함께
 * 보냈다) → 그 밖에는 출처 그대로({@code text}·{@code image}·{@code voice}·{@code share}). 서버는 사진첩과 카메라를 가르지 못해
 * 둘 다 {@code image}다.
 *
 * <p><b>요청</b>은 기간 안에 만들어진 해석 요청이고 <b>다시 보내기는 따로 세지 않는다</b> — 다시 보낸 요청의 결과는 원래 요청의
 * 결과에 합친다. 결과는 한 요청에 하나다.
 *
 * <ul>
 *   <li>{@code found} — 제안을 하나 이상 남겼다(다시 보내기가 남긴 것 포함).
 *   <li>{@code noSchedule} — 일정이 없었다({@code NO_SCHEDULE}).
 *   <li>{@code failed} — 실패했다({@code FAILED}).
 *   <li>{@code held} — 한도에 걸려 보관함에 있다({@code HELD}).
 *   <li>{@code answered} — 제안 없이 끝났다: 달력에 물은 말에 답했거나 대화에서 대기 카드를 닫았다({@code DONE}).
 *   <li>{@code inProgress} — 아직 끝나지 않았다({@code PENDING}·{@code RUNNING}·{@code WAITING}).
 * </ul>
 *
 * <p>결과를 정할 때 앞의 것이 이긴다: 제안이 있으면 발견, 없으면 마지막으로 보낸(다시 보내기 포함) 잡의 상태다.
 * 비율({@code foundRate}·{@code noScheduleRate}·{@code failedRate})은 요청 수에 대한 것이다.
 *
 * <p>{@code proposals}는 그 요청들이 남긴 제안 수이고 {@code registered}는 그중 캘린더에 들어간 수다(눌러서·자동·고쳐서 —
 * {@link RegistrationOutcomes}). {@code registrationRate = registered / proposals}다. 고쳐져 새 제안으로 바뀐 것
 * ({@code CORRECTED})과 다시 보내기가 거둔 옛 제안은 제안 수에 넣지 않는다.
 */
public record RequestSourceOutcome(
        String source,
        long requests,
        long users,
        long found,
        long noSchedule,
        long failed,
        long held,
        long answered,
        long inProgress,
        double foundRate,
        double noScheduleRate,
        double failedRate,
        long proposals,
        long registered,
        double registrationRate) {

    /** 연동한 방에서 사람이 누르지 않고 들어온 요청의 보낸 방식. 사용자 퍼널에서 빠진다. */
    public static final String MESSENGER = "messenger";

    public static RequestSourceOutcome of(
            String source,
            long requests,
            long users,
            long found,
            long noSchedule,
            long failed,
            long held,
            long answered,
            long inProgress,
            long proposals,
            long registered) {
        return new RequestSourceOutcome(
                source,
                requests,
                users,
                found,
                noSchedule,
                failed,
                held,
                answered,
                inProgress,
                ratio(found, requests),
                ratio(noSchedule, requests),
                ratio(failed, requests),
                proposals,
                registered,
                ratio(registered, proposals));
    }

    static double ratio(long part, long whole) {
        return whole == 0 ? 0d : (double) part / whole;
    }
}
