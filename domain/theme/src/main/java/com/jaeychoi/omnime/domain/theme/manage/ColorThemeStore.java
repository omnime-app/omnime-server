package com.jaeychoi.omnime.domain.theme.manage;

import java.util.List;

/** 관리 콘솔이 테마를 읽고 쓰는 자리. 앱이 읽는 {@code ColorThemeRepository}와 가른다 — 앱은 쓰지 않는다. */
public interface ColorThemeStore {

    /** 내린 것까지 모두, 보여 줄 순서대로. */
    List<ManagedColorTheme> findAll();

    /** 같은 id가 이미 있으면 거짓. */
    boolean insert(ManagedColorTheme theme);

    /** 그 id가 없으면 거짓. id는 바꾸지 않는다. */
    boolean update(ManagedColorTheme theme);
}
