package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdit;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopLine;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopSet;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopWords;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseUnmatched;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourse;

/**
 * 코스 고치기 카드가 읽는 모양 — "＋ 더한 곳", "→ 바꾼 곳(전 → 후)", "－ 뺀 곳", 건너뛴 줄과 까닭. 다른 제안에는 네 목록이 빈 배열이다.
 */
class ScheduleProposalCourseEditsResponseTest {

    private static final ObjectMapper JSON =
            new ObjectMapper().findAndRegisterModules().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private static final LocalDate DAY1 = LocalDate.of(2026, 10, 3);
    private static final LocalDate DAY2 = LocalDate.of(2026, 10, 4);

    @Test
    void drawsAddedChangedRemovedAndSkippedLines() throws Exception {
        CourseStopLine cafe = new CourseStopLine(UUID.randomUUID(), DAY1, LocalTime.of(10, 0), "안목 카페", "안목");
        CourseStopLine tofu = new CourseStopLine(UUID.randomUUID(), DAY2, null, "초당 순두부", null);
        CourseEdits edits = CourseEdits.said(List.of(
                        CourseEdit.add(new CourseStopSet(null, 2, LocalTime.of(15, 0), "경포대", null)),
                        CourseEdit.change(
                                new CourseStopWords("안목 카페", null, null, null),
                                new CourseStopSet(null, null, LocalTime.of(11, 0), null, null)),
                        CourseEdit.remove(new CourseStopWords("초당", null, null, null)),
                        CourseEdit.remove(new CourseStopWords("카페", null, null, null))))
                .matchedAgainst(new ItineraryCourse(
                        UUID.randomUUID(),
                        "강릉 여행",
                        OffsetDateTime.parse("2026-10-03T00:00+09:00"),
                        OffsetDateTime.parse("2026-10-05T00:00+09:00"),
                        DAY1,
                        DAY2,
                        List.of(cafe, tofu, new CourseStopLine(UUID.randomUUID(), DAY2, null, "주문진 카페", null))));

        JsonNode body = JSON.valueToTree(ScheduleProposalResponse.from(courseEdit(edits), List.of(), null, null));

        assertThat(body.path("type").asText()).isEqualTo("EDIT_COURSE");
        JsonNode course = body.path("courseEdits");
        assertThat(course.path("added").get(0).toString())
                .isEqualTo(
                        "{\"day\":\"2026-10-04\",\"tripDay\":null,\"time\":\"15:00\",\"title\":\"경포대\",\"location\":null}");
        JsonNode changed = course.path("changed").get(0);
        assertThat(changed.path("stopId").asText()).isEqualTo(cafe.id().toString());
        assertThat(changed.path("said").path("title").asText()).isEqualTo("안목 카페");
        assertThat(changed.path("set").path("time").asText()).isEqualTo("11:00");
        assertThat(changed.path("before").path("time").asText()).isEqualTo("10:00");
        assertThat(changed.path("after").path("time").asText()).isEqualTo("11:00");
        assertThat(changed.path("after").path("location").asText()).isEqualTo("안목");
        JsonNode removed = course.path("removed").get(0);
        assertThat(removed.path("stopId").asText()).isEqualTo(tofu.id().toString());
        assertThat(removed.path("before").path("title").asText()).isEqualTo("초당 순두부");
        JsonNode skipped = course.path("unmatched").get(0);
        assertThat(skipped.path("kind").asText()).isEqualTo("REMOVE");
        assertThat(skipped.path("said").path("title").asText()).isEqualTo("카페");
        assertThat(skipped.path("reason").asText()).isEqualTo(CourseUnmatched.Reason.MANY.name());
    }

    @Test
    void otherProposalsCarryEmptyLists() {
        JsonNode body = JSON.valueToTree(ScheduleProposalResponse.from(
                ScheduleProposal.pending(
                        UUID.randomUUID(),
                        null,
                        ProposalType.CANCEL,
                        List.of(UUID.randomUUID()),
                        List.of(),
                        ProposalReviewReason.AUTOMATION_MODE,
                        0.9,
                        false,
                        "치과 취소",
                        List.of(),
                        ScheduleDraft.empty(),
                        InterpretationTrace.unknown()),
                List.of(),
                null,
                null));

        JsonNode course = body.path("courseEdits");
        assertThat(course.path("added").isEmpty()).isTrue();
        assertThat(course.path("changed").isEmpty()).isTrue();
        assertThat(course.path("removed").isEmpty()).isTrue();
        assertThat(course.path("unmatched").isEmpty()).isTrue();
    }

    private static ScheduleProposal courseEdit(CourseEdits edits) {
        return ScheduleProposal.pending(
                UUID.randomUUID(),
                null,
                ProposalType.EDIT_COURSE,
                List.of(UUID.randomUUID()),
                List.of(),
                ProposalReviewReason.COURSE_UNMATCHED,
                0.9,
                false,
                "강릉 여행 코스 고쳐줘",
                List.of(),
                ScheduleDraft.empty(),
                InterpretationTrace.unknown(),
                List.of(),
                StepEdits.none(),
                null,
                0,
                edits);
    }
}
