package com.jaeychoi.omnime.domain.interpretation.proposal.course;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourseStop;

/** 코스에서 곳 찾기(D11)와 수락하는 순간 다시 맞추기. 여정은 10월 3일 ~ 4일이다. */
class CourseEditsTest {

    private static final LocalDate DAY1 = LocalDate.of(2026, 10, 3);
    private static final LocalDate DAY2 = LocalDate.of(2026, 10, 4);

    private final CourseStopLine cafeMorning = line("안목 카페", DAY1, "10:00", "강릉 안목");
    private final CourseStopLine cafeAfternoon = line("주문진 카페", DAY1, "15:00", null);
    private final CourseStopLine tofu = line("초당 순두부", DAY2, null, "초당동");

    /** 같은 날 카페가 둘이면 시각으로 좁힌다. */
    @Test
    void narrowsBySaidTime() {
        CourseEdits matched = CourseEdits.said(List.of(CourseEdit.remove(words("카페", null, null, "15:00"))))
                .matchedAgainst(course(cafeMorning, cafeAfternoon, tofu));

        assertThat(matched.lines()).extracting(CourseEdit::stopId).containsExactly(cafeAfternoon.id());
    }

    /** 이름에 없어도 장소가 말을 품으면 그 곳이다. */
    @Test
    void matchesByPlaceWhenTheNameDoesNotSayIt() {
        CourseEdits matched = CourseEdits.said(List.of(CourseEdit.remove(words("초당동", null, null, null))))
                .matchedAgainst(course(cafeMorning, tofu));

        assertThat(matched.lines()).extracting(CourseEdit::stopId).containsExactly(tofu.id());
    }

    /** 한 곳을 두 줄이 가리키면 뒤의 줄은 버린다 — 지운 곳을 다시 바꿀 수 없다. */
    @Test
    void dropsASecondLinePointingAtTheSameStop() {
        CourseEdits matched = CourseEdits.said(List.of(
                        CourseEdit.remove(words("초당 순두부", null, null, null)),
                        CourseEdit.change(words("초당", null, null, null), set(null, null, "10:00"))))
                .matchedAgainst(course(tofu));

        assertThat(matched.lines()).extracting(CourseEdit::kind).containsExactly(CourseEdit.Kind.REMOVE);
        assertThat(matched.unmatched()).isEmpty();
    }

    /** 이미 그 날·그 시각이면 바꿀 것이 없다. */
    @Test
    void dropsAChangeThatChangesNothing() {
        CourseEdits matched = CourseEdits.said(
                        List.of(CourseEdit.change(words("안목 카페", null, null, null), set(DAY1, null, "10:00"))))
                .matchedAgainst(course(cafeMorning));

        assertThat(matched.isEmpty()).isTrue();
    }

    /**
     * 수락하는 순간에는 맞춰 둔 줄을 id로 다시 찾는다. 그사이 이름이 바뀌어도 같은 곳이고, 지워졌으면 그 줄만 건너뛴다 — 못 찾은 줄로
     * 적지 않는다(해석할 때 이미 있던 곳이다).
     */
    @Test
    void rematchesByIdAndSkipsStopsRemovedMeanwhile() {
        CourseEdits proposed = CourseEdits.said(List.of(
                        CourseEdit.change(words("안목 카페", null, null, null), set(null, null, "11:00")),
                        CourseEdit.remove(words("초당 순두부", null, null, null))))
                .matchedAgainst(course(cafeMorning, tofu));
        CourseStopLine renamed = new CourseStopLine(cafeMorning.id(), DAY1, LocalTime.of(10, 30), "카페 안목", null);

        CourseEdits atAccept = proposed.matchedAgainst(course(renamed));

        assertThat(atAccept.lines()).hasSize(1);
        assertThat(atAccept.lines().getFirst().after())
                .as("지금 값 위에 바꿀 칸을 얹는다")
                .isEqualTo(new DraftCourseStop(DAY1, LocalTime.of(11, 0), "카페 안목", null));
        assertThat(atAccept.unmatched()).isEmpty();
    }

    /** 곳만 말한 요청이 여정을 고를 때 — 이름이 걸리면(여럿이어도) 그 여정에 있다. 더하기만으로는 어느 여정도 가리키지 못한다. */
    @Test
    void pointsIntoATripThatHasTheStopEvenTwice() {
        ItineraryCourse trip = course(cafeMorning, cafeAfternoon);

        assertThat(CourseEdits.said(List.of(CourseEdit.remove(words("카페", null, null, null))))
                        .pointsInto(trip))
                .isTrue();
        assertThat(CourseEdits.said(List.of(CourseEdit.add(set(DAY1, "경포대", null))))
                        .pointsInto(trip))
                .isFalse();
    }

    private static CourseStopWords words(String title, LocalDate day, Integer tripDay, String time) {
        return new CourseStopWords(title, day, tripDay, time == null ? null : LocalTime.parse(time));
    }

    private static CourseStopSet set(LocalDate day, String title, String time) {
        return new CourseStopSet(day, null, time == null ? null : LocalTime.parse(time), title, null);
    }

    private static CourseStopLine line(String title, LocalDate day, String time, String location) {
        return new CourseStopLine(UUID.randomUUID(), day, time == null ? null : LocalTime.parse(time), title, location);
    }

    private static ItineraryCourse course(CourseStopLine... stops) {
        return new ItineraryCourse(
                UUID.randomUUID(),
                "강릉 여행",
                OffsetDateTime.parse("2026-10-03T00:00+09:00"),
                OffsetDateTime.parse("2026-10-05T00:00+09:00"),
                DAY1,
                DAY2,
                List.of(stops));
    }
}
