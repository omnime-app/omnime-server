package com.jaeychoi.omnime.domain.support.investigate;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.support.ops.OpsMasking;

/**
 * 조사 결과의 근거를 장부와 맞춘다. 모델이 무엇을 썼든 여기서 걸러진 것만 운영자에게 간다.
 *
 * <ul>
 *   <li>확인된 것 한 줄은 {@code [e1,e3]}로 시작해야 하고, 그 번호가 모두 이번 실행의 장부에 있어야 한다. 아니면 뺀다
 *   <li>남은 줄이 없으면 결론 없음({@code INCONCLUSIVE})
 *   <li>안내 코드값은 그것을 받치는 번호가 남은 확인된 것에 쓰였을 때만 남는다. 아니면 {@code NONE}
 *   <li>글은 운영 채널로 가므로 가린다
 * </ul>
 */
public final class EvidenceCheck {

    private static final Pattern CITED =
            Pattern.compile("^\\s*\\[(e\\d+(?:\\s*,\\s*e\\d+)*)\\]\\s*(.+)$", Pattern.DOTALL);
    private static final int MAX_LINE = 300;
    private static final int MAX_LINES = 12;

    public Investigation verify(SubmittedInvestigation submitted) {
        Set<String> ledger = submitted.evidence().stream().map(Evidence::id).collect(Collectors.toSet());
        List<Investigation.Finding> kept = new ArrayList<>();
        int dropped = 0;
        for (String line : submitted.findings()) {
            Matcher matcher = CITED.matcher(line == null ? "" : line);
            if (!matcher.matches()) {
                dropped++;
                continue;
            }
            List<String> ids = List.of(matcher.group(1).replace(" ", "").split(","));
            String statement = matcher.group(2).strip();
            if (statement.isEmpty() || !ledger.containsAll(ids) || kept.size() >= MAX_LINES) {
                dropped++;
                continue;
            }
            kept.add(new Investigation.Finding(ids, clip(OpsMasking.mask(statement))));
        }
        Set<String> cited = new LinkedHashSet<>();
        kept.forEach(finding -> cited.addAll(finding.evidenceIds()));
        UserGuidance guidance = !kept.isEmpty()
                        && !submitted.guidanceEvidence().isEmpty()
                        && cited.containsAll(submitted.guidanceEvidence())
                ? submitted.guidance()
                : UserGuidance.NONE;
        List<String> gaps = submitted.gaps().stream()
                .filter(gap -> gap != null && !gap.isBlank())
                .limit(MAX_LINES)
                .map(gap -> clip(OpsMasking.mask(gap.strip())))
                .toList();
        return new Investigation(
                kept.isEmpty() ? Investigation.Outcome.INCONCLUSIVE : Investigation.Outcome.CONFIRMED,
                kept,
                gaps,
                submitted.evidence(),
                dropped,
                guidance);
    }

    private static String clip(String text) {
        return text.length() <= MAX_LINE ? text : text.substring(0, MAX_LINE) + "…";
    }
}
