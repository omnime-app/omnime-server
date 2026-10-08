package com.jaeychoi.omnime.domain.admin.word;

import java.util.List;

/**
 * 넣기의 결과.
 *
 * @param added 새로 넣었거나 빠졌다가 되살린 낱말
 * @param skipped 이미 살아 있어 그대로 둔 낱말(정리한 모양)
 */
public record AddedBannedWords(List<AdminBannedWord> added, List<String> skipped) {

    public AddedBannedWords {
        added = List.copyOf(added);
        skipped = List.copyOf(skipped);
    }
}
