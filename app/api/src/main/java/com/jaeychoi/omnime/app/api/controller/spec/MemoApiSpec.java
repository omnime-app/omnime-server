package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.MemoController.MemoDeleteRequest;
import com.jaeychoi.omnime.app.api.controller.MemoController.MemoEditRequest;
import com.jaeychoi.omnime.app.api.controller.MemoController.MemoPageResponse;
import com.jaeychoi.omnime.app.api.controller.MemoController.MemoResponse;
import com.jaeychoi.omnime.app.api.controller.MemoController.MemoWriteRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Memo", description = "메모장 — 아직 일정이 되지 못한 흐릿한 계획")
public interface MemoApiSpec {

    @Operation(
            summary = "메모 목록",
            description =
                    """
                    쓴 시각(writtenAt)이 늦은 것부터. 고친 메모는 고친 시각으로 바뀌어 맨 위로 온다.
                    다음 페이지는 받은 nextCursor를 그대로 돌려준다. 커서는 마지막 줄의 쓴 시각과 id를 들고 있어, 넘기는 사이에
                    메모를 고쳐도 뒤 페이지가 겹치거나 빠지지 않는다(고친 메모는 처음부터 다시 읽을 때 맨 위에 보인다).
                    totalElements는 첫 페이지에만 있고 뒷 페이지에서는 null이다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "size가 1..50 밖이거나 커서가 틀림")
    MemoPageResponse list(
            Jwt accessToken,
            @Parameter(description = "이전 응답의 nextCursor. 없으면 처음부터") String cursor,
            @Parameter(description = "한 페이지 크기. 기본 10, 1..50") Integer size);

    @Operation(summary = "메모 한 장")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "그런 메모가 없음 (다른 사용자의 메모도 이것이다)")
    MemoResponse get(Jwt accessToken, UUID id);

    @Operation(
            summary = "메모 쓰기",
            description =
                    """
                    앞뒤 공백을 걷어 내고 저장한다. 걷어 내고 남는 것이 없으면 400이다.
                    **글자 수는 요금제로 막는다**(`/me/plan`의 `limits.maxMemoLength` — 무료 500·Plus 1,500, Java 문자열 길이 즉
                    UTF-16 단위). 넘으면 402 `MEMO_LENGTH_LIMIT`다.
                    **메모 수도 요금제로 막는다**(`limits.maxMemos` — 무료 30·Plus 100). 다 차면 402 `MEMO_COUNT_LIMIT`다. 기다린다고
                    풀리지 않는다 — 메모를 지우거나 구독해야 한다. 구독이 끝나 이미 한도보다 많이 가진 메모는 그대로 두고 새로 쓰는
                    것만 막는다.
                    """)
    @ApiResponse(responseCode = "201", description = "저장됨")
    @ApiResponse(responseCode = "400", description = "빈 메모")
    @ApiResponse(responseCode = "402", description = "요금제 한도를 넘음 (code MEMO_LENGTH_LIMIT 또는 MEMO_COUNT_LIMIT)")
    ResponseEntity<MemoResponse> write(Jwt accessToken, MemoWriteRequest request);

    @Operation(
            summary = "메모 고치기",
            description =
                    """
                    글을 바꾸고 **쓴 시각(writtenAt)을 지금으로 바꾼다** — 고친 메모는 그때 새로 쓴 것으로 본다. 목록 맨 위로 온다.
                    글 규칙은 쓰기와 같다(빈 메모 400, 글자 수 402 `MEMO_LENGTH_LIMIT`). 메모 수 한도는 보지 않는다.
                    """)
    @ApiResponse(responseCode = "200", description = "고친 메모")
    @ApiResponse(responseCode = "400", description = "빈 메모")
    @ApiResponse(responseCode = "402", description = "글자 수가 요금제 한도를 넘음 (code MEMO_LENGTH_LIMIT)")
    @ApiResponse(responseCode = "404", description = "그런 메모가 없음 (다른 사용자의 메모도 이것이다)")
    MemoResponse edit(Jwt accessToken, UUID id, MemoEditRequest request);

    @Operation(summary = "메모 지우기", description = "한도와 무관하게 언제나 지울 수 있다.")
    @ApiResponse(responseCode = "204", description = "지웠다")
    @ApiResponse(responseCode = "404", description = "그런 메모가 없음 (이미 지웠거나 다른 사용자의 메모)")
    ResponseEntity<Void> delete(Jwt accessToken, UUID id);

    @Operation(
            summary = "메모 여러 장 한꺼번에 지우기",
            description =
                    """
                    메모장 목록에서 고른 메모를 한 번에 지운다. **이미 없는 메모(다른 기기에서 보냈거나 지운 것)와 다른 사용자의 메모는
                    건너뛴다** — 하나 때문에 나머지를 못 지우지 않는다. 한 번에 100개까지. 한도와 무관하다.
                    """)
    @ApiResponse(responseCode = "204", description = "지웠다(건너뛴 것이 있어도)")
    @ApiResponse(responseCode = "400", description = "100개보다 많이 골랐다")
    ResponseEntity<Void> deleteAll(Jwt accessToken, MemoDeleteRequest request);
}
