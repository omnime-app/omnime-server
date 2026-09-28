package com.jaeychoi.omnime.domain.interpretation.proposal.course;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourseStop;

/**
 * 이미 있는 여정의 코스를 어떻게 고칠지 — 반영할 줄({@code lines}), 찾지 못해 건너뛴 줄({@code unmatched}), 반영하기 직전의 코스
 * ({@code before}, 되돌리기의 재료). 하위 작업 고치기({@code StepEdits})와 같은 자리에 선다.
 *
 * <p><b>곳은 이름으로 가리키고, 말한 날·시각으로 좁힌다</b>(2026-09-29 결정 D11). 모델은 사용자의 코스를 보지 못한다 — 사용자가 한
 * 말("카페", "둘째 날 3시")로 서버가 실제 줄을 찾는다. 이름이 같은(띄어쓰기·대소문자 무시) 줄이 하나면 그것, 없으면 이름이나 장소에
 * 그 말을 품은 줄이 하나일 때 그것이다.
 *
 * <p><b>찾기는 비우는 쪽으로 기운다.</b> 좁혀도 둘 이상이거나 하나도 없으면 그 줄은 건너뛰고 까닭과 함께 {@code unmatched}에 남긴다 —
 * 엉뚱한 곳을 지우는 것이 한 번 더 묻는 것보다 나쁘다. 대상 일정 찾기·하위 작업 찾기와 같은 원칙이다. 한 곳을 두 줄이 가리키면 뒤의
 * 줄은 버린다 — 지운 곳을 다시 바꾸는 일을 한 트랜잭션에서 할 수 없다.
 */
public record CourseEdits(List<CourseEdit> lines, List<CourseUnmatched> unmatched, List<CourseStopLine> before) {

    private static final CourseEdits NONE = new CourseEdits(List.of(), List.of(), List.of());

    public CourseEdits {
        lines = lines == null ? List.of() : List.copyOf(lines);
        unmatched = unmatched == null ? List.of() : List.copyOf(unmatched);
        before = before == null ? List.of() : List.copyOf(before);
    }

    public static CourseEdits none() {
        return NONE;
    }

    /** 모델이 말한 그대로의 줄들 — 아직 어느 코스에도 맞추지 않았다. */
    public static CourseEdits said(List<CourseEdit> lines) {
        return new CourseEdits(lines, List.of(), List.of());
    }

    /** 반영할 줄이 없는가. 건너뛴 줄만 있어도 비었다. */
    public boolean isEmpty() {
        return lines.isEmpty();
    }

    /** 그 여정에서 무엇을 가리켰는지 모르는 줄(대상을 정하기 전)이 있는가. */
    public boolean awaitsMatching() {
        return lines.stream().anyMatch(line -> line.kind() != CourseEdit.Kind.ADD && line.stopId() == null);
    }

    /**
     * {@code course}(지금 코스)에 맞춘다. 이미 맞춘 줄은 id로 다시 찾고(그사이 지워졌으면 건너뛴다), 맞추지 않은 줄은 이름으로 찾는다.
     * 몇째 날("둘째 날")은 여정의 첫 날에서 세어 풀고, 날을 대지 않은 더하기는 첫 날에 둔다. 바꿀 것이 없게 된 바꾸기(이미 그 날·그 시각)는 버린다. 해석할 때도, 수락하는 순간에도
     * 이것을 부른다 — 수락하는 순간의 코스가 반영의 기준이다.
     */
    public CourseEdits matchedAgainst(ItineraryCourse course) {
        List<CourseStopLine> stops = course.stops();
        List<CourseEdit> matched = new ArrayList<>();
        List<CourseUnmatched> missed = new ArrayList<>(unmatched);
        Set<Integer> claimed = new HashSet<>();
        for (CourseEdit said : lines) {
            CourseEdit line = said.on(course.firstDay());
            if (line.kind() == CourseEdit.Kind.ADD) {
                matched.add(line);
                continue;
            }
            Located located = line.stopId() != null ? byId(line.stopId(), stops) : locate(line.said(), stops);
            if (located.index() < 0) {
                if (line.stopId() == null) {
                    missed.add(new CourseUnmatched(line.kind(), line.said(), located.reason()));
                }
                continue;
            }
            if (!claimed.add(located.index())) {
                continue;
            }
            CourseEdit found = line.matchedTo(stops.get(located.index()));
            if (found.changesSomething()) {
                matched.add(found);
            }
        }
        return new CourseEdits(matched, missed, before);
    }

    /**
     * 대기 중인 새 여정 제안의 코스({@code course}, 아직 id가 없다)에 이 고치기를 얹은 코스. 대화에서 "[1] 강릉 · pending" 뒤에
     * "경포대는 빼줘"라고 하면 찾을 확정 코스가 없다 — 초안의 코스를 고친 새 제안을 낸다({@code ScheduleInterpretationService}).
     * 찾는 규칙은 확정 코스와 같다. 코스의 차례는 지키고 더한 곳은 뒤에 붙인다.
     */
    public Corrected appliedTo(DraftCourse course, LocalDate firstDay) {
        List<CourseStopLine> stops = course.stops().stream()
                .map(stop -> new CourseStopLine(null, stop.day(), stop.time(), stop.title(), stop.location()))
                .toList();
        List<DraftCourseStop> next = new ArrayList<>(course.stops());
        Set<Integer> removed = new HashSet<>();
        Set<Integer> claimed = new HashSet<>();
        List<DraftCourseStop> added = new ArrayList<>();
        List<CourseUnmatched> missed = new ArrayList<>();
        boolean changed = false;
        for (CourseEdit said : lines) {
            CourseEdit line = said.on(firstDay);
            if (line.kind() == CourseEdit.Kind.ADD) {
                added.add(line.after());
                changed = true;
                continue;
            }
            Located located = locate(line.said(), stops);
            if (located.index() < 0) {
                missed.add(new CourseUnmatched(line.kind(), line.said(), located.reason()));
                continue;
            }
            if (!claimed.add(located.index())) {
                continue;
            }
            CourseEdit found = line.matchedTo(stops.get(located.index()));
            if (line.kind() == CourseEdit.Kind.REMOVE) {
                removed.add(located.index());
                changed = true;
            } else if (found.changesSomething()) {
                next.set(located.index(), found.after());
                changed = true;
            }
        }
        List<DraftCourseStop> kept = new ArrayList<>();
        for (int index = 0; index < next.size(); index++) {
            if (!removed.contains(index)) {
                kept.add(next.get(index));
            }
        }
        kept.addAll(added);
        return new Corrected(new DraftCourse(kept, course.truncated()), List.copyOf(missed), changed);
    }

    /**
     * 이 여정의 코스에 가리킨 곳이 <b>있는지</b> — 여행 이름 없이 곳만 말한 요청이 여정을 고를 때 쓴다(D10). 여럿 걸려도 있는 것이다
     * (어느 줄인지는 대상을 정한 뒤에 가린다). 가리킨 곳이 하나도 없는 고치기(더하기뿐)는 어느 여정도 가리키지 못한다.
     */
    public boolean pointsInto(ItineraryCourse course) {
        return lines.stream()
                .filter(line -> line.kind() != CourseEdit.Kind.ADD && line.said() != null)
                .anyMatch(line -> locate(line.said().on(course.firstDay()), course.stops())
                                .reason()
                        != CourseUnmatched.Reason.NOT_FOUND);
    }

    /** 반영하기 직전의 코스를 남긴 사본. 되돌리기의 재료다. */
    public CourseEdits withBefore(List<CourseStopLine> stops) {
        return new CourseEdits(lines, unmatched, stops);
    }

    /**
     * 가리킨 말로 줄 하나를 찾는다. 날·시각을 말했으면 먼저 그것으로 좁히고, 이름이 같은 줄 → 이름·장소가 말을 품은 줄 차례로 본다.
     * 둘 이상이면 고르지 않는다.
     */
    private static Located locate(CourseStopWords said, List<CourseStopLine> stops) {
        String wanted = said == null ? "" : normalized(said.title());
        if (wanted.isEmpty()) {
            return Located.missing(CourseUnmatched.Reason.NOT_FOUND);
        }
        List<Integer> pool = new ArrayList<>();
        for (int index = 0; index < stops.size(); index++) {
            CourseStopLine stop = stops.get(index);
            if ((said.day() == null || said.day().equals(stop.day()))
                    && (said.time() == null || said.time().equals(stop.time()))) {
                pool.add(index);
            }
        }
        List<Integer> exact = pool.stream()
                .filter(index -> normalized(stops.get(index).title()).equals(wanted))
                .toList();
        if (!exact.isEmpty()) {
            return exact.size() == 1 ? Located.at(exact.getFirst()) : Located.missing(CourseUnmatched.Reason.MANY);
        }
        List<Integer> containing = pool.stream()
                .filter(index -> normalized(stops.get(index).title()).contains(wanted)
                        || normalized(stops.get(index).location()).contains(wanted))
                .toList();
        if (containing.isEmpty()) {
            return Located.missing(CourseUnmatched.Reason.NOT_FOUND);
        }
        return containing.size() == 1
                ? Located.at(containing.getFirst())
                : Located.missing(CourseUnmatched.Reason.MANY);
    }

    private static Located byId(UUID stopId, List<CourseStopLine> stops) {
        for (int index = 0; index < stops.size(); index++) {
            if (stopId.equals(stops.get(index).id())) {
                return Located.at(index);
            }
        }
        return Located.missing(CourseUnmatched.Reason.NOT_FOUND);
    }

    private static String normalized(String value) {
        return value == null ? "" : value.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    /** 찾은 줄의 자리, 못 찾았으면 -1과 까닭. */
    private record Located(int index, CourseUnmatched.Reason reason) {

        static Located at(int index) {
            return new Located(index, null);
        }

        static Located missing(CourseUnmatched.Reason reason) {
            return new Located(-1, reason);
        }
    }

    /**
     * 새 여정 초안의 코스를 고친 결과.
     *
     * @param changed 코스가 실제로 달라졌는가. 아니면 고친 제안을 내지 않는다
     */
    public record Corrected(DraftCourse course, List<CourseUnmatched> unmatched, boolean changed) {}
}
