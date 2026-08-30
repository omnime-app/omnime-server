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
 */
public record ScheduleOrigin(String platform, String channelName, String externalMessageId) {

    private static final ScheduleOrigin NONE = new ScheduleOrigin(null, null, null);

    public static ScheduleOrigin none() {
        return NONE;
    }

    public boolean isPresent() {
        return platform != null;
    }
}
