package com.jaeychoi.omnime.domain.interpretation.earlier;

import java.util.List;

/**
 * 앞 턴 하나 — 사용자가 한 말과 그 턴이 남긴 줄들.
 *
 * @param said 그 턴에 보낸 말들(잘라 둔 글). 보낸 차례다
 * @param entries 그 턴의 줄. 빈손으로 끝난 턴이면 비어 있다
 */
public record EarlierTurn(List<String> said, List<EarlierEntry> entries) {

    public EarlierTurn {
        said = List.copyOf(said);
        entries = List.copyOf(entries);
    }
}
