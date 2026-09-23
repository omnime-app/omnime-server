package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * 있는 하위 작업을 어떻게 고칠지 — 이름 바꾸기·지우기·체크·체크 풀기. 더할 줄은 여기가 아니라
 * {@link ScheduleProposal#proposedSteps()}에 있다(더하기만 있는 {@link ProposalType#ADD_STEPS}와 같은 칸).
 *
 * <p><b>줄은 제목으로 가리킨다.</b> 줄의 id는 저장할 때마다 새로 나서, 제안이 기다리는 동안 목록이 한 번만
 * 바뀌어도 id로는 아무것도 못 찾는다. 해석할 때 사용자가 한 말("빨래")로 실제 줄("빨래 개기")을 찾아 그
 * 제목으로 바꿔 두고, 반영할 때 그 순간의 목록에서 한 번 더 찾는다.
 *
 * <p><b>찾기는 비우는 쪽으로 기운다.</b> 한 줄만 걸리면 그 줄이고, 둘 이상 걸리거나 하나도 안 걸리면 못
 * 찾은 것이다 — 대상 일정 찾기와 같은 원칙이다. 엉뚱한 줄을 지우는 것이 한 번 더 묻는 것보다 나쁘다.
 */
public record StepEdits(List<StepRename> renames, List<String> removals, List<String> checks, List<String> unchecks) {

    public StepEdits {
        renames = renames == null
                ? List.of()
                : renames.stream()
                        .filter(rename -> rename != null && !isBlank(rename.from()) && !isBlank(rename.to()))
                        .map(rename -> new StepRename(
                                rename.from().strip(), rename.to().strip()))
                        .filter(rename -> !rename.from().equals(rename.to()))
                        .toList();
        removals = cleaned(removals);
        checks = cleaned(checks);
        unchecks = cleaned(unchecks);
    }

    public static StepEdits none() {
        return new StepEdits(List.of(), List.of(), List.of(), List.of());
    }

    public boolean isEmpty() {
        return renames.isEmpty() && removals.isEmpty() && checks.isEmpty() && unchecks.isEmpty();
    }

    /**
     * 사용자가 한 말을 {@code current}의 실제 제목으로 바꾼다. 못 찾은 말은 빠지고 {@link Matched#unmatched()}에
     * 남는다.
     */
    public Matched matchAgainst(List<StepLine> current) {
        List<String> unmatched = new ArrayList<>();
        List<StepRename> matchedRenames = new ArrayList<>();
        for (StepRename rename : renames) {
            find(rename.from(), current)
                    .ifPresentOrElse(
                            title -> matchedRenames.add(new StepRename(title, rename.to())),
                            () -> unmatched.add(rename.from()));
        }
        return new Matched(
                new StepEdits(
                        matchedRenames,
                        matchAll(removals, current, unmatched),
                        matchAll(checks, current, unmatched),
                        matchAll(unchecks, current, unmatched)),
                List.copyOf(unmatched));
    }

    /**
     * 고친 뒤의 목록. {@code current}의 제목으로 이미 맞춰 둔 편집({@link #matchAgainst} 뒤)을 받는다.
     * 이름을 바꾼 줄은 <b>해낸 표시를 그대로 가진다</b> — 글자를 고쳤다고 한 일을 지우지 않는다.
     */
    public List<StepLine> applyTo(List<StepLine> current, List<String> additions) {
        List<StepLine> next = new ArrayList<>();
        for (StepLine line : current) {
            if (removals.contains(line.title())) {
                continue;
            }
            String title = renames.stream()
                    .filter(rename -> rename.from().equals(line.title()))
                    .map(StepRename::to)
                    .findFirst()
                    .orElse(line.title());
            boolean done = checks.contains(line.title()) || (line.done() && !unchecks.contains(line.title()));
            next.add(new StepLine(title, done));
        }
        Set<String> present = new LinkedHashSet<>();
        next.forEach(line -> present.add(line.title()));
        for (String addition : additions == null ? List.<String>of() : additions) {
            if (present.add(addition)) {
                next.add(new StepLine(addition, false));
            }
        }
        return next;
    }

    /**
     * 말 하나로 줄 하나를 찾는다. 글자가 같은 줄(띄어쓰기·대소문자 무시)이 하나면 그것, 없으면 말을 품은
     * 줄이 하나일 때 그것이다. 둘 이상이면 고르지 않는다.
     */
    static Optional<String> find(String words, List<StepLine> current) {
        String wanted = normalized(words);
        if (wanted.isEmpty()) {
            return Optional.empty();
        }
        List<String> exact = current.stream()
                .map(StepLine::title)
                .filter(title -> normalized(title).equals(wanted))
                .distinct()
                .toList();
        if (!exact.isEmpty()) {
            return exact.size() == 1 ? Optional.of(exact.getFirst()) : Optional.empty();
        }
        List<String> containing = current.stream()
                .map(StepLine::title)
                .filter(title -> normalized(title).contains(wanted))
                .distinct()
                .toList();
        return containing.size() == 1 ? Optional.of(containing.getFirst()) : Optional.empty();
    }

    private static List<String> matchAll(List<String> words, List<StepLine> current, List<String> unmatched) {
        List<String> titles = new ArrayList<>();
        for (String word : words) {
            find(word, current).ifPresentOrElse(titles::add, () -> unmatched.add(word));
        }
        return titles.stream().distinct().toList();
    }

    private static String normalized(String value) {
        return value == null ? "" : value.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private static List<String> cleaned(List<String> values) {
        return values == null
                ? List.of()
                : values.stream()
                        .filter(value -> !isBlank(value))
                        .map(String::strip)
                        .distinct()
                        .toList();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** 실제 제목으로 맞춘 편집과, 끝내 못 찾은 말. */
    public record Matched(StepEdits edits, List<String> unmatched) {}
}
