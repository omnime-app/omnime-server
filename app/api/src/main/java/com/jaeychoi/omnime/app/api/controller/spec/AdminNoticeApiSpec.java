package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AdminNoticeController.AdminNoticeDetailResponse;
import com.jaeychoi.omnime.app.api.controller.AdminNoticeController.AdminNoticeSummaryResponse;
import com.jaeychoi.omnime.app.api.controller.AdminNoticeController.NoticeEditRequest;
import com.jaeychoi.omnime.app.api.controller.AdminNoticeController.NoticeWriteRequest;
import com.jaeychoi.omnime.support.common.PageResult;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminNoticeApiSpec {

    @Operation(
            summary = "공지 목록",
            description =
                    """
                    **발행 여부를 가리지 않는다.** 사용자용 목록과 갈리는 지점이 이것이다 — 예약해 둔 글도
                    나와야 고칠 수 있고, publishedAt이 앞으로면 아직 사용자에게 보이지 않는다는 뜻이다.
                    고정 우선, 그다음 발행일 최신순. 본문은 실리지 않는다.
                    한 페이지는 최대 100건이고 기본은 20건이다. VIEWER 이상이면 볼 수 있다.
                    감사 로그를 남기지 않는다 — 공지는 원래 모두에게 공개되는 글이라 지킬 것이 없다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "page 또는 size가 허용 범위를 벗어남")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    PageResult<AdminNoticeSummaryResponse> list(Jwt admin, int page, int size);

    @Operation(
            summary = "공지 상세",
            description =
                    """
                    아직 발행되지 않은 공지도 열린다. 예약해 둔 글을 고치려면 먼저 열어야 한다.
                    VIEWER 이상이면 볼 수 있다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    @ApiResponse(responseCode = "404", description = "그런 공지가 없다")
    AdminNoticeDetailResponse detail(Jwt admin, UUID id);

    @Operation(
            summary = "공지 작성",
            description =
                    """
                    **publishedAt이 곧 예약이다.** 앞으로 두면 그때까지 사용자에게 보이지 않는다 —
                    사용자용 조회가 이미 `publishedAt <= now`만 주므로 별도 상태나 워커를 두지 않는다.
                    본문은 마크다운이다. 본문 속 사진(`![설명](url)`)은 `/admin/v1/notice-images`로 올린 것만 되고 40장까지다 —
                    다른 사이트 사진은 NOTICE_IMAGE_FOREIGN, 다 올리지 않았거나 다른 공지에 쓰인 사진은 NOTICE_IMAGE_UNAVAILABLE,
                    40장을 넘으면 NOTICE_IMAGE_LIMIT_EXCEEDED. 저장하면 본문 속 사진이 이 공지에 묶인다.
                    OPERATOR 이상만 쓸 수 있다. 감사 로그(PUBLISH_NOTICE)를 남긴다.
                    응답은 방금 쓴 공지의 상세다.
                    """)
    @ApiResponse(responseCode = "201", description = "작성 완료")
    @ApiResponse(
            responseCode = "400",
            description = "제목·본문·발행 시각이 비었거나 제목이 200자를 넘음, 또는 본문의 사진이 잘못됨(code NOTICE_IMAGE_*)")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람(VIEWER는 쓸 수 없다)")
    ResponseEntity<AdminNoticeDetailResponse> write(
            Jwt admin, NoticeWriteRequest request, HttpServletRequest httpRequest);

    @Operation(
            summary = "공지 수정",
            description =
                    """
                    **보내지 않은 칸은 그대로 둔다.** 전체를 보내게 하면 두 관리자가 같은 공지를 열어 두었을 때
                    나중 저장이 앞의 수정을 통째로 되돌린다.
                    바꿀 것을 하나도 주지 않으면 400이다 — 값을 채우면 통과하므로 요청이 잘못된 것이다.
                    본문을 보내면 사진 검사는 작성과 같고, 본문에서 빠진 사진은 묶음이 풀려 하루 뒤 지워진다.
                    OPERATOR 이상만 고칠 수 있다. 감사 로그(EDIT_NOTICE)를 남긴다.
                    """)
    @ApiResponse(responseCode = "200", description = "수정 완료")
    @ApiResponse(
            responseCode = "400",
            description = "바꿀 칸을 하나도 주지 않았거나 값이 허용 범위를 벗어남, 또는 본문의 사진이 잘못됨(code NOTICE_IMAGE_*)")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람(VIEWER는 고칠 수 없다)")
    @ApiResponse(responseCode = "404", description = "그런 공지가 없다")
    AdminNoticeDetailResponse edit(Jwt admin, UUID id, NoticeEditRequest request, HttpServletRequest httpRequest);

    @Operation(
            summary = "공지 삭제",
            description =
                    """
                    **되돌릴 수 없다.** 지워진 뒤에는 그 글이 있었다는 사실을 감사 로그(DELETE_NOTICE) 말고는
                    말할 자리가 없다. 없는 공지를 지워 달라고 하면 404다 — 조용히 성공으로 답하면 운영자는
                    지웠다고 믿는데 화면에는 그대로 남아 있는 상태가 생긴다.
                    OPERATOR 이상만 지울 수 있다.
                    """)
    @ApiResponse(responseCode = "204", description = "삭제 완료")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람(VIEWER는 지울 수 없다)")
    @ApiResponse(responseCode = "404", description = "그런 공지가 없다")
    ResponseEntity<Void> delete(Jwt admin, UUID id, HttpServletRequest httpRequest);
}
