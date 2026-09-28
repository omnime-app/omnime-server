package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdit;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopSet;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopWords;

/**
 * 모델이 {@code COURSE}로 답할 때 드는 칸 — 있는 여정의 코스를 어떻게 할지. 읽는 쪽이 모델의 {@code at}·{@code place}를
 * {@code time}·{@code location}으로 옮기고, 날이 수("둘째 날" → 2)면 {@code tripDay}로 옮겨 둔다.
 *
 * <p>하위 작업({@link InterpretedStepChanges})과 가르는 이유는 <b>줄의 모양이 다르기 때문이다.</b> 하위 작업은 제목 하나이지만
 * 코스의 곳은 날·시각·이름·장소를 갖고, 바꾸는 것도 그 넷이다.
 *
 * <p>곳은 <b>사용자가 한 말</b>로 가리킨다({@code change[].stop}, {@code remove[]}). 모델은 사용자의 코스를 볼 수 없어 실제 줄을
 * 모른다 — 실제 줄은 서버가 찾는다({@link CourseEdits#matchedAgainst}). 이름도 장소도 없는 줄은 가리킬 수 없어 버린다.
 *
 * <p>날과 시각을 <b>글로</b> 받는다 — {@link InterpretedCourseStop}과 같은 이유로, 모델이 {@code "둘째 날"}을 적어도 역직렬화가
 * 죽지 않고 그 칸만 없는 것으로 읽는다.
 */
public record InterpretedCourseChanges(List<Stop> add, List<Change> change, List<Stop> remove) {

    /** 곳 하나. {@code tripDay}는 여정의 몇째 날(1이 첫 날)이다 — 모델은 있는 여정의 기간을 모른다. */
    public record Stop(String day, Integer tripDay, String time, String title, String location) {

        CourseStopSet toSet() {
            return new CourseStopSet(dayOf(day), tripDay, timeOf(time), title, location);
        }

        /** 가리킨 말. 이름이 없으면 장소로 가리킨다. 둘 다 없으면 가리킬 수 없다. */
        CourseStopWords toWords() {
            String name = title != null && !title.isBlank() ? title : location;
            return name == null || name.isBlank() ? null : new CourseStopWords(name, dayOf(day), tripDay, timeOf(time));
        }
    }

    /** 바꿀 곳({@code stop}, 가리킨 말)과 바꿀 칸({@code set}, 빈 칸은 그대로). */
    public record Change(Stop stop, Stop set) {}

    /** 말한 차례대로 더하기 → 바꾸기 → 빼기. 아직 어느 코스에도 맞추지 않았다. */
    public CourseEdits edits() {
        List<CourseEdit> lines = new ArrayList<>();
        orEmpty(add).stream()
                .filter(Objects::nonNull)
                .map(Stop::toSet)
                .map(InterpretedCourseChanges::named)
                .filter(Objects::nonNull)
                .map(CourseEdit::add)
                .forEach(lines::add);
        for (Change item : orEmpty(change)) {
            if (item == null || item.stop() == null || item.set() == null) {
                continue;
            }
            CourseStopWords said = item.stop().toWords();
            CourseStopSet set = item.set().toSet();
            if (said != null && set.changesAField()) {
                lines.add(CourseEdit.change(said, set));
            }
        }
        orEmpty(remove).stream()
                .filter(Objects::nonNull)
                .map(Stop::toWords)
                .filter(Objects::nonNull)
                .map(CourseEdit::remove)
                .forEach(lines::add);
        return CourseEdits.said(lines);
    }

    public boolean changesAnything() {
        return !edits().isEmpty();
    }

    /** 이름이 없으면 장소를 이름으로 쓴다(새 여정의 코스와 같다). 둘 다 없으면 더할 것이 없다. */
    private static CourseStopSet named(CourseStopSet stop) {
        if (stop.title() != null) {
            return stop;
        }
        return stop.location() == null
                ? null
                : new CourseStopSet(stop.day(), stop.tripDay(), stop.time(), stop.location(), stop.location());
    }

    /** 시각까지 붙여 온 날({@code 2026-10-03T10:00+09:00})도 앞의 날짜만 읽는다. */
    private static LocalDate dayOf(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.strip();
        try {
            return LocalDate.parse(text.length() > 10 ? text.substring(0, 10) : text);
        } catch (DateTimeParseException unreadable) {
            return null;
        }
    }

    private static LocalTime timeOf(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalTime.parse(value.strip());
        } catch (DateTimeParseException unreadable) {
            return null;
        }
    }

    private static <T> List<T> orEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }
}
