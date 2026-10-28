package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.InquiryApiSpec;
import com.jaeychoi.omnime.domain.inquiry.CountUnreadInquiryAnswers;
import com.jaeychoi.omnime.domain.inquiry.GetMyInquiry;
import com.jaeychoi.omnime.domain.inquiry.Inquiry;
import com.jaeychoi.omnime.domain.inquiry.InquiryCategory;
import com.jaeychoi.omnime.domain.inquiry.InquiryDetail;
import com.jaeychoi.omnime.domain.inquiry.InquiryNote;
import com.jaeychoi.omnime.domain.inquiry.InquiryStatus;
import com.jaeychoi.omnime.domain.inquiry.InquirySummary;
import com.jaeychoi.omnime.domain.inquiry.ListMyInquiries;
import com.jaeychoi.omnime.domain.inquiry.SubmitInquiry;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * 문의 접수와 문의함(내 문의 목록·상세·읽지 않은 답 수). 정지된 계정도 이 경로는 열려 있다({@code ActiveAccountFilter}) — 정지 사유를 묻고
 * 답을 보는 길이다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/inquiries")
public class InquiryController implements InquiryApiSpec {

    private final SubmitInquiry submitInquiry;
    private final ListMyInquiries listMyInquiries;
    private final GetMyInquiry getMyInquiry;
    private final CountUnreadInquiryAnswers countUnreadInquiryAnswers;

    @Override
    @PostMapping
    public ResponseEntity<InquiryResponse> submit(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody InquirySubmitRequest request) {
        Inquiry inquiry = submitInquiry.submit(
                AuthenticatedUserId.of(accessToken),
                request.category(),
                request.title(),
                request.content(),
                request.contactEmail());
        return ResponseEntity.status(HttpStatus.CREATED).body(new InquiryResponse(inquiry.id(), inquiry.status()));
    }

    @Override
    @GetMapping
    public CursorPage<InquirySummaryResponse> list(
            @AuthenticationPrincipal Jwt accessToken,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        CursorPage<InquirySummary> page = listMyInquiries.list(AuthenticatedUserId.of(accessToken), cursor, limit);
        return new CursorPage<>(
                page.content().stream().map(InquirySummaryResponse::from).toList(), page.nextCursor(), page.hasNext());
    }

    @Override
    @GetMapping("/unread-count")
    public UnreadInquiryCountResponse unreadCount(@AuthenticationPrincipal Jwt accessToken) {
        return new UnreadInquiryCountResponse(countUnreadInquiryAnswers.count(AuthenticatedUserId.of(accessToken)));
    }

    @Override
    @GetMapping("/{id}")
    public InquiryDetailResponse detail(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return InquiryDetailResponse.from(getMyInquiry.open(AuthenticatedUserId.of(accessToken), id));
    }

    /**
     * <b>이름을 {@code Request}로 두지 않는다.</b> springdoc은 중첩 record를 <b>단순 이름</b>으로
     * 스키마에 올려서, 같은 이름이 둘이면 하나가 다른 하나를 덮는다. 실제로 이 저장소의 생성된
     * 스펙에서 {@code POST /v1/inquiries}가 오랫동안 해석 요청의 본문으로 적혀 있었다 — 스펙만 보고
     * 부르면 400을 받는데, 생성물이라 사람이 손으로 고칠 수도 없다.
     */
    public record InquirySubmitRequest(
            @NotNull InquiryCategory category,
            @NotBlank @Size(max = 200) String title,
            // 상한이 없던 때는 누구나 수만 자짜리 행을 계속 쌓을 수 있었다. 문의 한 건으로 넉넉한 길이다.
            @NotBlank @Size(max = 5000) String content,
            @Email @Size(max = 320) String contactEmail) {}

    public record InquiryResponse(UUID id, InquiryStatus status) {}

    /**
     * 문의함 한 줄. 본문·답변은 상세에만 있다. {@code answeredAt}은 답이 없으면 {@code null}. {@code unreadAnswer}는 답이나 중간 안내가
     * 마지막으로 연 뒤에 왔다는 뜻이다 — 이름은 답만 보던 때의 것이고 앱 1.12.0이 이 이름으로 읽는다.
     */
    public record InquirySummaryResponse(
            UUID id,
            InquiryCategory category,
            String title,
            InquiryStatus status,
            Instant createdAt,
            Instant answeredAt,
            boolean unreadAnswer) {

        static InquirySummaryResponse from(InquirySummary summary) {
            return new InquirySummaryResponse(
                    summary.id(),
                    summary.category(),
                    summary.title(),
                    summary.status(),
                    summary.createdAt(),
                    summary.answeredAt(),
                    summary.unreadAnswer());
        }
    }

    /**
     * 내 문의 하나. 답한 관리자와 답장 받을 이메일은 싣지 않는다. {@code answer}·{@code answeredAt}은 답이 없으면 {@code null}.
     *
     * @param notes 답 전에 받은 중간 안내, 오래된 것부터. 없으면 빈 배열
     * @param answeredDirectly 사람을 거치지 않고 바로 답했다. 답이 없으면 {@code false}
     */
    public record InquiryDetailResponse(
            UUID id,
            InquiryCategory category,
            String title,
            String content,
            InquiryStatus status,
            Instant createdAt,
            String answer,
            Instant answeredAt,
            List<InquiryNoteResponse> notes,
            boolean answeredDirectly) {

        static InquiryDetailResponse from(InquiryDetail detail) {
            return new InquiryDetailResponse(
                    detail.id(),
                    detail.category(),
                    detail.title(),
                    detail.content(),
                    detail.status(),
                    detail.createdAt(),
                    detail.answer(),
                    detail.answeredAt(),
                    detail.notes().stream().map(InquiryNoteResponse::from).toList(),
                    detail.answeredDirectly());
        }
    }

    /** 중간 안내 한 줄. 이름에 {@code Inquiry}를 붙인 까닭은 {@link InquirySubmitRequest}와 같다(신고의 안내와 겹치지 않게). */
    public record InquiryNoteResponse(String body, Instant createdAt) {

        static InquiryNoteResponse from(InquiryNote note) {
            return new InquiryNoteResponse(note.body(), note.createdAt());
        }
    }

    public record UnreadInquiryCountResponse(long count) {}
}
