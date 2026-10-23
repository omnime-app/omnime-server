package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import com.jaeychoi.omnime.app.api.controller.NoticeController.NoticePageResponse;
import com.jaeychoi.omnime.app.api.controller.NoticeController.NoticeResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Notice", description = "공지사항 목록·상세 조회")
@SecurityRequirements // 인증 없이 호출한다
public interface NoticeApiSpec {

    @Operation(summary = "공지사항 목록 조회", description = "발행된 공지를 고정 우선, 발행일 최신순으로 페이지네이션해 돌려준다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "page 또는 size 파라미터가 허용 범위를 벗어남")
    NoticePageResponse list(int page, int size);

    @Operation(
            summary = "공지사항 상세 조회",
            description =
                    """
                    발행된 공지 하나. `content`는 마크다운 원문이고, 앱은 그것을 서버가 나눈 `blocks`로 그린다 —
                    기기마다 마크다운을 다르게 읽지 않게 서버가 한 번만 읽는다.
                    블록 `type`: `heading`(level 1·2, spans), `paragraph`(spans), `list`(ordered, start, items[].spans),
                    `image`(url, width, height, alt?), `divider`. span은 `text`·`bold`·`link?`이고 줄 바꿈은 text 안의 `\\n`.
                    모르는 type은 건너뛴다 — 종류는 늘 수 있다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "해당 id의 발행된 공지가 없음")
    NoticeResponse detail(UUID id);
}
