package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jaeychoi.omnime.app.api.controller.spec.NoticeApiSpec;
import com.jaeychoi.omnime.domain.notice.GetNotice;
import com.jaeychoi.omnime.domain.notice.ListNotices;
import com.jaeychoi.omnime.domain.notice.Notice;
import com.jaeychoi.omnime.domain.notice.NoticeBlock;
import com.jaeychoi.omnime.domain.notice.NoticeDetail;
import com.jaeychoi.omnime.domain.notice.NoticeSpan;
import com.jaeychoi.omnime.domain.notice.NoticeSummary;
import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

import lombok.RequiredArgsConstructor;

/** 인증 없이 열려 있다({@code SecurityConfiguration}의 {@code /v1/notices/**}). 점검 공지는 로그인 전에도 보여야 한다. */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/notices")
public class NoticeController implements NoticeApiSpec {

    private final ListNotices listNotices;
    private final GetNotice getNotice;

    @Override
    @GetMapping
    public NoticePageResponse list(
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return NoticePageResponse.from(listNotices.list(new PageRequest(page, size)));
    }

    @Override
    @GetMapping("/{id}")
    public NoticeResponse detail(@PathVariable UUID id) {
        return NoticeResponse.from(getNotice.byId(id));
    }

    public record NoticeSummaryResponse(UUID id, String title, boolean pinned, Instant publishedAt) {

        static NoticeSummaryResponse from(NoticeSummary summary) {
            return new NoticeSummaryResponse(summary.id(), summary.title(), summary.pinned(), summary.publishedAt());
        }
    }

    public record NoticePageResponse(List<NoticeSummaryResponse> content, int page, int size, long totalElements) {

        static NoticePageResponse from(PageResult<NoticeSummary> result) {
            return new NoticePageResponse(
                    result.content().stream().map(NoticeSummaryResponse::from).toList(),
                    result.page(),
                    result.size(),
                    result.totalElements());
        }
    }

    /** {@code content}는 마크다운 원문이고 앱은 {@code blocks}를 그린다. 원문을 함께 주는 것은 다른 화면(웹 등)이 원문을 쓸 수 있게다. */
    public record NoticeResponse(
            UUID id,
            String title,
            String content,
            List<NoticeBlockResponse> blocks,
            boolean pinned,
            Instant publishedAt) {

        static NoticeResponse from(NoticeDetail detail) {
            Notice notice = detail.notice();
            return new NoticeResponse(
                    notice.id(),
                    notice.title(),
                    notice.content(),
                    detail.blocks().stream().map(NoticeBlockResponse::from).toList(),
                    notice.pinned(),
                    notice.publishedAt());
        }
    }

    /**
     * 덩어리 하나. 종류마다 쓰는 칸이 달라 쓰지 않는 칸은 응답에서 빠진다 — 늘 {@code null}로 나가는 칸이 있으면 앱이 그것을 채워질 값으로
     * 오해한다. 앱은 모르는 {@code type}을 건너뛴다.
     *
     * @param type {@code heading}·{@code paragraph}·{@code list}·{@code image}·{@code divider}
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record NoticeBlockResponse(
            String type,
            Integer level,
            List<NoticeSpanResponse> spans,
            Boolean ordered,
            Integer start,
            List<NoticeListItemResponse> items,
            String url,
            Integer width,
            Integer height,
            String alt) {

        static NoticeBlockResponse from(NoticeBlock block) {
            return switch (block) {
                case NoticeBlock.Heading heading -> new NoticeBlockResponse(
                        "heading", heading.level(), spans(heading.spans()), null, null, null, null, null, null, null);
                case NoticeBlock.Paragraph paragraph -> new NoticeBlockResponse(
                        "paragraph", null, spans(paragraph.spans()), null, null, null, null, null, null, null);
                case NoticeBlock.ItemList list -> new NoticeBlockResponse(
                        "list",
                        null,
                        null,
                        list.ordered(),
                        list.start(),
                        list.items().stream()
                                .map(item -> new NoticeListItemResponse(spans(item.spans())))
                                .toList(),
                        null,
                        null,
                        null,
                        null);
                case NoticeBlock.Image image -> new NoticeBlockResponse(
                        "image", null, null, null, null, null, image.url(), image.width(), image.height(), image.alt());
                case NoticeBlock.Divider ignored -> new NoticeBlockResponse(
                        "divider", null, null, null, null, null, null, null, null, null);
            };
        }

        private static List<NoticeSpanResponse> spans(List<NoticeSpan> spans) {
            return spans.stream()
                    .map(span -> new NoticeSpanResponse(span.text(), span.bold(), span.link()))
                    .toList();
        }
    }

    /** 글 한 토막. 줄 바꿈은 {@code text} 안의 {@code \n}이다. 링크가 없으면 {@code link}가 빠진다. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record NoticeSpanResponse(String text, boolean bold, String link) {}

    public record NoticeListItemResponse(List<NoticeSpanResponse> spans) {}
}
