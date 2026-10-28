package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminInquiryApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.inquiry.AdminInquiryDetail;
import com.jaeychoi.omnime.domain.admin.inquiry.AdminInquirySummary;
import com.jaeychoi.omnime.domain.admin.inquiry.AnswerInquiry;
import com.jaeychoi.omnime.domain.admin.inquiry.GetAdminInquiry;
import com.jaeychoi.omnime.domain.admin.inquiry.ListAdminInquiries;
import com.jaeychoi.omnime.domain.admin.ops.AdminSupportCase;
import com.jaeychoi.omnime.domain.admin.ops.GetAdminSupportCase;
import com.jaeychoi.omnime.domain.inquiry.InquiryCategory;
import com.jaeychoi.omnime.domain.inquiry.InquiryStatus;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * 관리 콘솔의 문의 처리. 읽기 둘과 쓰기 하나로 끝난다 — 콘솔이 문의를 고치거나 지울 수 있으면,
 * 사용자가 쓴 글과 관리자가 쓴 글을 나눠 둔 것이 소용없어진다.
 *
 * <p><b>등급이 갈린다.</b> 목록과 상세는 {@code VIEWER} 이상이고 답변은 {@code OPERATOR} 이상이다 —
 * 지표를 보라고 만든 계정이 사용자에게 나가는 글을 쓸 수 있으면 안 된다.
 *
 * <p><b>토큰의 등급을 믿지 않고 계정을 다시 읽는다.</b> 이유는 {@link AuthorizeAdminAccess}에 있다.
 *
 * <p>목록에는 본문도 연락처도 실리지 않고, 상세의 연락처는 서버가 가려서 내려보낸다. 원문을 주는
 * 경로는 없다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/inquiries")
public class AdminInquiryController implements AdminInquiryApiSpec {

    private final AuthorizeAdminAccess authorize;
    private final ListAdminInquiries listAdminInquiries;
    private final GetAdminInquiry getAdminInquiry;
    private final AnswerInquiry answerInquiry;
    private final GetAdminSupportCase getAdminSupportCase;

    /**
     * {@code status}를 열거로 받는다. 문자열로 받으면 오타가 "맞는 것이 하나도 없는 빈 목록"으로
     * 보이고, 콘솔이 그것을 밀린 문의가 없는 것으로 그린다.
     */
    @Override
    @GetMapping
    public CursorPage<AdminInquirySummaryResponse> list(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) InquiryStatus status,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer size) {
        authorize.require(adminId(admin), AdminRole.VIEWER);

        CursorPage<AdminInquirySummary> page =
                listAdminInquiries.list(status == null ? null : status.name(), cursor, size);
        return new CursorPage<>(
                page.content().stream().map(AdminInquirySummaryResponse::from).toList(),
                page.nextCursor(),
                page.hasNext(),
                page.totalElements());
    }

    /** 이 조회는 감사 로그를 남긴다. 남기는 자리는 유스케이스 안이다 — 컨트롤러를 하나 더 만들어도 함께 남는다. */
    @Override
    @GetMapping("/{id}")
    public AdminInquiryDetailResponse detail(
            @AuthenticationPrincipal Jwt admin, @PathVariable UUID id, HttpServletRequest request) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.VIEWER);

        return AdminInquiryDetailResponse.from(getAdminInquiry.byId(adminId, id, ClientIp.of(request)));
    }

    /** 이 문의의 운영 건. 등급은 상세와 같다(VIEWER 이상). 건이 없으면 404 — 콘솔은 칸을 그리지 않는다. */
    @Override
    @GetMapping("/{id}/support-case")
    public AdminSupportCase supportCase(@AuthenticationPrincipal Jwt admin, @PathVariable UUID id) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getAdminSupportCase.ofInquiry(id);
    }

    /** 답변은 한 번뿐이다. 이미 답한 문의는 409로 돌아간다. */
    @Override
    @PostMapping("/{id}/answer")
    public AdminInquiryDetailResponse answer(
            @AuthenticationPrincipal Jwt admin,
            @PathVariable UUID id,
            @Valid @RequestBody AnswerRequest request,
            HttpServletRequest httpRequest) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);

        return AdminInquiryDetailResponse.from(
                answerInquiry.answer(adminId, id, request.answer(), ClientIp.of(httpRequest)));
    }

    private static UUID adminId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }

    /** 답변 길이의 상한. 콘솔의 입력 칸이 감당할 수 있는 만큼이고, 그보다 긴 글은 메일로 보낼 일이다. */
    public record AnswerRequest(@NotBlank @Size(max = 5000) String answer) {}

    /**
     * 목록 한 줄. <b>본문과 연락처가 없다</b> — 없는 것이 이 record의 요점이라, 필드를 더하기 전에
     * {@link ListAdminInquiries}의 이유를 먼저 읽는다.
     */
    public record AdminInquirySummaryResponse(
            UUID id,
            InquiryCategory category,
            String title,
            InquiryStatus status,
            Instant createdAt,
            Instant answeredAt,
            String userNickname) {

        static AdminInquirySummaryResponse from(AdminInquirySummary summary) {
            return new AdminInquirySummaryResponse(
                    summary.id(),
                    InquiryCategory.valueOf(summary.category()),
                    summary.title(),
                    InquiryStatus.valueOf(summary.status()),
                    summary.createdAt(),
                    summary.answeredAt(),
                    summary.userNickname());
        }
    }

    public record AdminInquiryDetailResponse(
            UUID id,
            InquiryCategory category,
            String title,
            String content,
            String contactEmail,
            InquiryStatus status,
            Instant createdAt,
            String answer,
            Instant answeredAt,
            String answeredByEmail,
            InquiryUserResponse user) {

        static AdminInquiryDetailResponse from(AdminInquiryDetail detail) {
            return new AdminInquiryDetailResponse(
                    detail.id(),
                    InquiryCategory.valueOf(detail.category()),
                    detail.title(),
                    detail.content(),
                    detail.contactEmail(),
                    InquiryStatus.valueOf(detail.status()),
                    detail.createdAt(),
                    detail.answer(),
                    detail.answeredAt(),
                    detail.answeredByEmail(),
                    new InquiryUserResponse(detail.userId(), detail.userNickname()));
        }
    }

    /** 작성자. 콘솔이 여기서 회원 상세로 넘어가므로 id가 함께 나간다. */
    public record InquiryUserResponse(UUID id, String nickname) {}
}
