package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminNoticeApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.notice.AdminNoticeDetail;
import com.jaeychoi.omnime.domain.admin.notice.AdminNoticeSummary;
import com.jaeychoi.omnime.domain.admin.notice.DeleteNotice;
import com.jaeychoi.omnime.domain.admin.notice.EditNotice;
import com.jaeychoi.omnime.domain.admin.notice.GetAdminNotice;
import com.jaeychoi.omnime.domain.admin.notice.ListAdminNotices;
import com.jaeychoi.omnime.domain.admin.notice.NoticeDraft;
import com.jaeychoi.omnime.domain.admin.notice.NoticeEdit;
import com.jaeychoi.omnime.domain.admin.notice.WriteNotice;
import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

import lombok.RequiredArgsConstructor;

/**
 * 관리 콘솔의 공지 작성. 사용자용 {@link NoticeController}와 <b>보는 범위가 다르다</b> — 그쪽은
 * 발행된 것만 주지만 여기는 예약해 둔 것도 함께 준다. 예약한 글을 고치려면 먼저 목록에 있어야 한다.
 *
 * <p><b>등급이 갈린다.</b> 목록과 상세는 {@code VIEWER} 이상이고 쓰기·편집·삭제는
 * {@code OPERATOR} 이상이다 — 문의 답변과 같은 선이다. 지표를 보라고 만든 계정이 사용자 전체에게
 * 나가는 글을 쓸 수 있으면 안 된다.
 *
 * <p><b>토큰의 등급을 믿지 않고 계정을 다시 읽는다.</b> 이유는 {@link AuthorizeAdminAccess}에 있다.
 *
 * <p>조회는 감사 로그를 남기지 않는다. 공지는 원래 모두에게 공개되는 글이라 읽은 것을 기록해서
 * 지킬 것이 없다 — 문의와 갈리는 지점이 이것이다. 쓰기 셋은 전부 남는다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/notices")
public class AdminNoticeController implements AdminNoticeApiSpec {

    private final AuthorizeAdminAccess authorize;
    private final ListAdminNotices listAdminNotices;
    private final GetAdminNotice getAdminNotice;
    private final WriteNotice writeNotice;
    private final EditNotice editNotice;
    private final DeleteNotice deleteNotice;

    /**
     * 페이지 번호로 넘긴다. 게시판이라 "몇 쪽 중 몇 쪽"과 총 건수가 보여야 하고, 커서로는 그 둘을
     * 말할 수 없다. 상한 판정은 {@link PageRequest}가 한다 — 컨트롤러에 파라미터 제약을 붙이면
     * ApiSpec을 구현하는 메서드가 제약을 재정의하는 꼴이 되어 Bean Validation이 거부한다.
     */
    @Override
    @GetMapping
    public PageResult<AdminNoticeSummaryResponse> list(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        authorize.require(adminId(admin), AdminRole.VIEWER);

        PageResult<AdminNoticeSummary> result = listAdminNotices.list(new PageRequest(page, size));
        return new PageResult<>(
                result.content().stream().map(AdminNoticeSummaryResponse::from).toList(),
                result.page(),
                result.size(),
                result.totalElements());
    }

    @Override
    @GetMapping("/{id}")
    public AdminNoticeDetailResponse detail(@AuthenticationPrincipal Jwt admin, @PathVariable UUID id) {
        authorize.require(adminId(admin), AdminRole.VIEWER);

        return AdminNoticeDetailResponse.from(getAdminNotice.byId(id));
    }

    /** 발행 시각을 앞으로 두면 그때까지 사용자에게 보이지 않는다. 예약 발행이 시각 하나로 끝나는 이유다. */
    @Override
    @PostMapping
    public ResponseEntity<AdminNoticeDetailResponse> write(
            @AuthenticationPrincipal Jwt admin,
            @Valid @RequestBody NoticeWriteRequest request,
            HttpServletRequest httpRequest) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);

        AdminNoticeDetail written = writeNotice.write(
                adminId,
                new NoticeDraft(request.title(), request.content(), request.pinned(), request.publishedAt()),
                ClientIp.of(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(AdminNoticeDetailResponse.from(written));
    }

    /** 보내지 않은 칸은 그대로 둔다. 바꿀 것이 하나도 없으면 400이다 — 판정은 {@link NoticeEdit}이 한다. */
    @Override
    @PatchMapping("/{id}")
    public AdminNoticeDetailResponse edit(
            @AuthenticationPrincipal Jwt admin,
            @PathVariable UUID id,
            @Valid @RequestBody NoticeEditRequest request,
            HttpServletRequest httpRequest) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);

        AdminNoticeDetail edited = editNotice.edit(
                adminId,
                id,
                new NoticeEdit(request.title(), request.content(), request.pinned(), request.publishedAt()),
                ClientIp.of(httpRequest));
        return AdminNoticeDetailResponse.from(edited);
    }

    @Override
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal Jwt admin, @PathVariable UUID id, HttpServletRequest httpRequest) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);

        deleteNotice.delete(adminId, id, ClientIp.of(httpRequest));
        return ResponseEntity.noContent().build();
    }

    private static UUID adminId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }

    /**
     * <b>이름을 {@code Request}로 두지 않는다.</b> springdoc은 중첩 record를 <b>단순 이름</b>으로
     * 스키마에 올려서, 같은 이름이 둘이면 하나가 다른 하나를 덮는다 — 이 저장소의 생성된 스펙에서
     * 실제로 한 번 일어난 일이다.
     *
     * <p>길이 상한은 {@code notices} 표의 것이다. 제목이 200자를 넘으면 표가 거절하는데, 그것은
     * 500으로 나가므로 여기서 400으로 먼저 가른다.
     */
    public record NoticeWriteRequest(
            @NotBlank @Size(max = 200) String title,
            // 앱 화면에 그대로 뜨는 글이다. 상한이 없으면 실수로 붙여 넣은 문서 하나가 공지 목록을 무겁게 만든다.
            @NotBlank @Size(max = 20000) String content,
            boolean pinned,
            @NotNull Instant publishedAt) {}

    /**
     * 수정. <b>{@code null}은 "그대로 두기"다</b> — 전체를 보내게 하면 두 관리자가 같은 공지를 열어
     * 두었을 때 나중 저장이 앞의 수정을 통째로 되돌린다.
     *
     * <p>그래서 {@code @NotBlank}가 아니라 {@code @Size(min = 1)}이다. 보내지 않은 것과 빈 문자열을
     * 보낸 것은 다르고, 앞의 것만 통과해야 한다.
     */
    public record NoticeEditRequest(
            @Size(min = 1, max = 200) String title,
            @Size(min = 1, max = 20000) String content,
            Boolean pinned,
            Instant publishedAt) {}

    /**
     * 목록 한 줄. <b>본문이 없다</b> — 목록은 "무엇이 올라가 있나"까지만 답한다.
     *
     * <p>{@code publishedAt}이 앞으로면 아직 사용자에게 보이지 않는다. 그 사실이 목록에서 보여야
     * 운영자가 "썼는데 왜 안 보이지"를 겪지 않는다.
     */
    public record AdminNoticeSummaryResponse(
            UUID id, String title, boolean pinned, Instant publishedAt, Instant createdAt) {

        static AdminNoticeSummaryResponse from(AdminNoticeSummary summary) {
            return new AdminNoticeSummaryResponse(
                    summary.id(), summary.title(), summary.pinned(), summary.publishedAt(), summary.createdAt());
        }
    }

    /** 쓰기와 편집이 돌려주는 것도 이 모양이다. 화면이 저장 직후 값을 다시 읽지 않는다. */
    public record AdminNoticeDetailResponse(
            UUID id, String title, String content, boolean pinned, Instant publishedAt, Instant createdAt) {

        static AdminNoticeDetailResponse from(AdminNoticeDetail detail) {
            return new AdminNoticeDetailResponse(
                    detail.id(),
                    detail.title(),
                    detail.content(),
                    detail.pinned(),
                    detail.publishedAt(),
                    detail.createdAt());
        }
    }
}
