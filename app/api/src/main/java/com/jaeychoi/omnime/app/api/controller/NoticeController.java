package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.domain.notice.GetNotice;
import com.jaeychoi.omnime.domain.notice.ListNotices;
import com.jaeychoi.omnime.domain.notice.Notice;
import com.jaeychoi.omnime.domain.notice.NoticeSummary;
import com.jaeychoi.omnime.domain.notice.PageRequest;
import com.jaeychoi.omnime.domain.notice.PageResult;

import io.swagger.v3.oas.annotations.security.SecurityRequirements;

/** 인증 없이 열려 있다({@code SecurityConfiguration}의 {@code /v1/notices/**}). 점검 공지는 로그인 전에도 보여야 한다. */
@Validated
@SecurityRequirements // 인증 없이 호출한다
@RestController
@RequestMapping("/v1/notices")
public class NoticeController {

    private static final int MAX_PAGE_SIZE = 100;

    private final ListNotices listNotices;
    private final GetNotice getNotice;

    public NoticeController(ListNotices listNotices, GetNotice getNotice) {
        this.listNotices = listNotices;
        this.getNotice = getNotice;
    }

    @GetMapping
    public NoticePageResponse list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size) {
        return NoticePageResponse.from(listNotices.list(new PageRequest(page, size)));
    }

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

    public record NoticeResponse(UUID id, String title, String content, boolean pinned, Instant publishedAt) {

        static NoticeResponse from(Notice notice) {
            return new NoticeResponse(
                    notice.id(), notice.title(), notice.content(), notice.pinned(), notice.publishedAt());
        }
    }
}
