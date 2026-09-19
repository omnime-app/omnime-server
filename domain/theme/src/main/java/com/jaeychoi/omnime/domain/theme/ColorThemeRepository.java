package com.jaeychoi.omnime.domain.theme;

import java.util.List;

public interface ColorThemeRepository {

    /** 내보내기로 한 테마만, 보여 줄 순서대로. */
    List<ColorTheme> findPublished();
}
