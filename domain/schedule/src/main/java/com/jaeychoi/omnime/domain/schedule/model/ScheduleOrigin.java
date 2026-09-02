package com.jaeychoi.omnime.domain.schedule.model;

/**
 * 일정이 어느 원본에서 왔는지. 이 제품의 차별점인 "원본 소스 추적"을 담는다.
 *
 * <p>AI가 메신저 대화에서 찾아낸 일정은 사용자가 원본 메시지로 되돌아갈 수 있어야 한다.
 * {@link ScheduleSource}가 "직접 만들었는지 AI가 찾았는지"라면, 이쪽은 "구체적으로 어느
 * 메시지인지"다.
 *
 * <p><b>클라이언트가 정하지 않는다.</b> 손으로 만든 일정은 전부 비어 있고, AI 해석 경로만 채운다.
 * 요청 본문으로 받으면 출처를 위조할 수 있다.
 *
 * <p>{@code roomId}와 {@code channelName}이 <b>둘 다 있는 이유는 쓰임이 다르기 때문이다.</b> 이름은
 * 사용자에게 보여 주는 값이라 바뀌고 겹친다 — 워크스페이스마다 {@code #일반}이 있고, 팀 이름이 바뀌면
 * 어제의 일정과 오늘의 요청이 남남이 된다. 그래서 <b>맞대 보는 일은 제공자 안에서 변하지 않는
 * {@code roomId}로 하고, 이름은 화면에만 쓴다.</b>
 */
public record ScheduleOrigin(String platform, String roomId, String channelName, String externalMessageId) {

    private static final ScheduleOrigin NONE = new ScheduleOrigin(null, null, null, null);

    public static ScheduleOrigin none() {
        return NONE;
    }

    public boolean isPresent() {
        return platform != null;
    }
}
