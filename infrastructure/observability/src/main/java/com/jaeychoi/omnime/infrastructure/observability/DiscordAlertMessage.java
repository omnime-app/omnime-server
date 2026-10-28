package com.jaeychoi.omnime.infrastructure.observability;

import java.time.Instant;
import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.StackTraceElementProxy;

/**
 * 로그 사건 하나를 Discord 웹훅 본문(embed 하나)으로 옮긴다. 운영 채널이 Discord인 동안의 어댑터다 — 채널을 바꾸면
 * 이 파일만 갈아 끼운다. 설정 키·환경변수는 {@code alert.*}·{@code ALERT_*}로 채널 이름을 모른다.
 *
 * <p><b>싣는 것</b>: 앱 이름·프로필·인스턴스(어느 서버인지), 시각, 로거 이름과 스레드(어디서 났는지),
 * 상관 id(어느 요청이었는지), 사용자 id 앞 여덟 자, 로그 메시지, 예외 타입과 메시지, 스택 앞부분, 그리고 같은
 * 에러가 눌린 건수. 이만큼이면 채널에서 "무엇이 어디서 났고 얼마나 났는지"를 알고 파일 로그의 정확한 자리로 갈 수
 * 있다.
 *
 * <p><b>빼는 것</b>: MDC 전체를 통째로 옮기지 않는다. MDC는 누구나 아무 키나 넣을 수 있는 자리라,
 * 언젠가 누가 사용자 입력을 거기 담는 날 그것이 조용히 바깥 서비스로 흘러간다. 알림에 실을 키는 여기
 * 적힌 두 개로 못 박는다. 사용자 id도 앞 여덟 자만 싣는다 — 파일 로그를 찾기에는 충분하고, 채널은 바깥 서비스다.
 * 스택도 통째로 보내지 않는다 — 프레임 수와 글자 수 양쪽에 상한을 둔다. Discord는 embed 설명을 4096자, embed
 * 전체를 6000자에서 막고, 넘으면 알림이 통째로 거절된다.
 *
 * <p><b>누구도 부르지 않는다.</b> 로그 메시지에 {@code @everyone}이 섞여도 채널 사람들을 깨우지 않게
 * {@code allowed_mentions}를 비워 보낸다.
 *
 * <p>로그 메시지 자체는 그대로 싣는다. 이 저장소는 프롬프트 원문·모델 응답·사용자 입력·자격 증명을
 * 로그에 남기지 않으므로 로그는 이미 깨끗하다는 전제다. 전제가 깨지는 자리는 로그를 쓰는 쪽이지
 * 여기가 아니다.
 */
record DiscordAlertMessage(
        String applicationName, String environmentName, String instanceId, int stackFrames, ObjectMapper json) {

    /** 설명(4096)·제목(256)·전체(6000) 어느 상한에도 가지 않게 넉넉히 아래로 잡는다. */
    private static final int MAX_MESSAGE_LENGTH = 800;

    private static final int MAX_STACK_LENGTH = 1800;

    private static final int MAX_TITLE_LENGTH = 200;

    private static final int USER_ID_SHOWN = 8;

    /** 빨강. embed 왼쪽 띠 색이다. */
    private static final int ERROR_COLOR = 0xE5484D;

    /** 코드 블록을 닫는 표식이 스택 글에 섞이면 그 뒤가 블록 밖으로 새어 나와 서식이 깨진다. */
    private static final String FENCE = "```";

    String render(ILoggingEvent event, int suppressed) throws JsonProcessingException {
        return render(event, suppressed, java.util.Optional.empty());
    }

    /**
     * @param investigateButton 운영 봇으로 보낼 때 다는 [조사] 버튼의 글자. 웹훅은 누를 수 있는 버튼을 달 수 없어 비어 있다
     */
    String render(ILoggingEvent event, int suppressed, java.util.Optional<String> investigateButton)
            throws JsonProcessingException {
        Map<String, String> context = event.getMDCPropertyMap();
        String logger = event.getLoggerName();

        ObjectNode payload = json.createObjectNode();
        payload.putObject("allowed_mentions").putArray("parse");

        ObjectNode embed = payload.putArray("embeds").addObject();
        embed.put("title", truncate("ERROR · " + logger, MAX_TITLE_LENGTH));
        embed.put("description", description(event));
        embed.put("color", ERROR_COLOR);
        embed.put("timestamp", Instant.ofEpochMilli(event.getTimeStamp()).toString());

        ArrayNode fields = embed.putArray("fields");
        addField(fields, "환경", "%s / %s".formatted(applicationName, environmentName));
        addField(fields, "인스턴스", instanceId);
        addField(fields, "스레드", event.getThreadName());
        addField(fields, "requestId", context.getOrDefault("requestId", "-"));
        addField(fields, "userId", shortUserId(context.get("userId")));
        if (suppressed > 0) {
            addField(fields, "지난 알림 뒤 눌린 수", String.valueOf(suppressed));
        }
        investigateButton.ifPresent(id -> {
            ObjectNode button = json.createObjectNode();
            button.put("type", 2);
            button.put("style", 2);
            button.put("label", "조사");
            button.put("custom_id", id);
            ObjectNode row = json.createObjectNode();
            row.put("type", 1);
            row.putArray("components").add(button);
            payload.putArray("components").add(row);
        });
        return json.writeValueAsString(payload);
    }

    private String description(ILoggingEvent event) {
        String message = truncate(event.getFormattedMessage(), MAX_MESSAGE_LENGTH);
        String throwable = renderThrowable(event.getThrowableProxy());
        if (throwable.isEmpty()) {
            return message;
        }
        return message + "\n" + FENCE + "\n" + throwable.replace(FENCE, "'''") + "\n" + FENCE;
    }

    private static void addField(ArrayNode fields, String name, String value) {
        ObjectNode field = fields.addObject();
        field.put("name", name);
        field.put("value", value == null || value.isBlank() ? "-" : value);
        field.put("inline", true);
    }

    private static String shortUserId(String userId) {
        if (userId == null || userId.isBlank() || "-".equals(userId)) {
            return "-";
        }
        return userId.length() <= USER_ID_SHOWN ? userId : userId.substring(0, USER_ID_SHOWN) + "…";
    }

    private String renderThrowable(IThrowableProxy throwable) {
        if (throwable == null) {
            return "";
        }
        StringBuilder rendered = new StringBuilder(throwable.getClassName());
        if (throwable.getMessage() != null) {
            rendered.append(": ").append(throwable.getMessage());
        }
        StackTraceElementProxy[] frames = throwable.getStackTraceElementProxyArray();
        int shown = Math.min(stackFrames, frames.length);
        for (int index = 0; index < shown; index++) {
            rendered.append("\n\tat ").append(frames[index].getStackTraceElement());
        }
        if (frames.length > shown) {
            rendered.append("\n\t... ").append(frames.length - shown).append(" more");
        }
        return truncate(rendered.toString(), MAX_STACK_LENGTH);
    }

    private static String truncate(String value, int limit) {
        if (value == null) {
            return "";
        }
        return value.length() <= limit ? value : value.substring(0, limit) + "… (truncated)";
    }
}
