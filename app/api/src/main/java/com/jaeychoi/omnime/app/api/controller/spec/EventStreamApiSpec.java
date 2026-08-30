package com.jaeychoi.omnime.app.api.controller.spec;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Events", description = "사용자에게 일어난 일을 밀어 주는 서버 전송 이벤트 스트림")
public interface EventStreamApiSpec {

    @Operation(
            summary = "이벤트 스트림 구독",
            description =
                    """
                    text/event-stream으로 사용자 한 명의 사건을 밀어 준다. 이벤트 이름은 interpretation.completed · proposal.created · schedule.confirmed이고 본문에는 식별자만 실린다 — 내용은 각자의 조회 API로 읽는다.
                    스트림은 잡별이 아니라 사용자 단위다. 메신저에서 온 해석은 앱이 잡 id를 모르므로 잡별 스트림으로는 받을 수 없다.
                    끊겨 있던 사이의 사건은 다시 오지 않는다. GET /v1/interpretation-jobs/{id} 폴링이 그 구멍을 메우는 폴백이고, 앱은 아직 그쪽만 쓴다.
                    """)
    // SseEmitter를 그대로 두면 스펙에 그 자바 객체의 모양(timeout)이 실린다. 실제로 나가는 것은
    // event/data 줄이 이어지는 텍스트 스트림이므로 그렇게 적는다.
    @ApiResponse(
            responseCode = "200",
            description = "스트림 열림",
            content = @Content(mediaType = "text/event-stream", schema = @Schema(type = "string")))
    SseEmitter stream(Jwt accessToken);
}
