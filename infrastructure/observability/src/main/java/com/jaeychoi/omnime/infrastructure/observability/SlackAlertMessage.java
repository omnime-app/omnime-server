package com.jaeychoi.omnime.infrastructure.observability;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.StackTraceElementProxy;

/**
 * 로그 사건 하나를 슬랙 메시지 본문으로 옮긴다.
 *
 * <p><b>싣는 것</b>: 앱 이름·프로필·인스턴스(어느 서버인지), 시각, 로거 이름과 스레드(어디서 났는지),
 * 상관 id와 사용자 id(어느 요청이었는지), 로그 메시지, 예외 타입과 메시지, 스택 앞부분, 그리고 같은
 * 에러가 눌린 건수. 이만큼이면 슬랙에서 "무엇이 어디서 났고 얼마나 났는지"를 알고 파일 로그의
 * 정확한 자리로 갈 수 있다.
 *
 * <p><b>빼는 것</b>: MDC 전체를 통째로 옮기지 않는다. MDC는 누구나 아무 키나 넣을 수 있는 자리라,
 * 언젠가 누가 사용자 입력을 거기 담는 날 그것이 조용히 슬랙으로 흘러간다. 알림에 실을 키는 여기
 * 적힌 두 개로 못 박는다. 스택도 통째로 보내지 않는다 — 프레임 수와 글자 수 양쪽에 상한을 둔다.
 * 슬랙 블록은 3000자에서 잘리고, 잘리는 곳이 우리가 고른 자리가 아니면 무엇이 사라졌는지 모른다.
 *
 * <p>로그 메시지 자체는 그대로 싣는다. 이 저장소는 프롬프트 원문·모델 응답·사용자 입력·자격 증명을
 * 로그에 남기지 않으므로 로그는 이미 깨끗하다는 전제다. 전제가 깨지는 자리는 로그를 쓰는 쪽이지
 * 여기가 아니다.
 */
record SlackAlertMessage(
        String applicationName, String environmentName, String instanceId, int stackFrames, ObjectMapper json) {

    /** 슬랙 section 블록은 3000자에서 잘린다. 어느 쪽도 그 근처에 가지 않게 넉넉히 아래로 잡는다. */
    private static final int MAX_MESSAGE_LENGTH = 800;

    private static final int MAX_STACK_LENGTH = 1800;

    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC);

    String render(ILoggingEvent event, int suppressed) throws JsonProcessingException {
        Map<String, String> context = event.getMDCPropertyMap();
        String logger = event.getLoggerName();

        ObjectNode payload = json.createObjectNode();
        payload.put("text", "[%s/%s] ERROR %s".formatted(applicationName, environmentName, logger));

        ArrayNode blocks = payload.putArray("blocks");
        blocks.add(section(":rotating_light: *ERROR* · `%s` · `%s` · `%s`\n*%s*\n%s"
                .formatted(
                        applicationName,
                        environmentName,
                        instanceId,
                        logger,
                        truncate(event.getFormattedMessage(), MAX_MESSAGE_LENGTH))));
        blocks.add(facts(event, context, suppressed));

        String throwable = renderThrowable(event.getThrowableProxy());
        if (!throwable.isEmpty()) {
            blocks.add(section("```" + throwable + "```"));
        }
        return json.writeValueAsString(payload);
    }

    private ObjectNode facts(ILoggingEvent event, Map<String, String> context, int suppressed) {
        ObjectNode block = json.createObjectNode();
        block.put("type", "section");
        ArrayNode fields = block.putArray("fields");
        addField(fields, "at", TIMESTAMP.format(Instant.ofEpochMilli(event.getTimeStamp())));
        addField(fields, "thread", event.getThreadName());
        addField(fields, "requestId", context.getOrDefault("requestId", "-"));
        addField(fields, "userId", context.getOrDefault("userId", "-"));
        if (suppressed > 0) {
            addField(fields, "suppressed since last alert", String.valueOf(suppressed));
        }
        return block;
    }

    private void addField(ArrayNode fields, String label, String value) {
        ObjectNode field = fields.addObject();
        field.put("type", "mrkdwn");
        field.put("text", "*%s*\n%s".formatted(label, value));
    }

    private ObjectNode section(String markdown) {
        ObjectNode block = json.createObjectNode();
        block.put("type", "section");
        ObjectNode text = block.putObject("text");
        text.put("type", "mrkdwn");
        text.put("text", markdown);
        return block;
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
