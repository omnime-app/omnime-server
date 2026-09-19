package com.jaeychoi.omnime.domain.theme.manage;

import java.util.List;

/** 글자가 바탕 위에서 읽히지 않는 테마. 무엇이 모자란지를 그대로 돌려준다 — 고칠 곳을 찾게. */
public class UnreadableColorThemeException extends RuntimeException {

    private final List<String> problems;

    public UnreadableColorThemeException(String themeId, List<String> problems) {
        super("테마 " + themeId + "의 글자 대비가 모자란다: " + String.join("; ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems;
    }
}
