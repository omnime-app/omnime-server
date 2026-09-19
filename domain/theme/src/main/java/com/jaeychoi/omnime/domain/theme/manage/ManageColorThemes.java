package com.jaeychoi.omnime.domain.theme.manage;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.theme.ThemeContrast;

import lombok.RequiredArgsConstructor;

/**
 * 관리 콘솔의 테마 추가·수정. 저장하면 다음에 앱이 목록을 물을 때 새 목록이 내려간다 — 앱을 새로 내지 않는다.
 *
 * <p><b>글자가 읽히지 않는 테마는 저장하지 않는다</b>({@link ThemeContrast}). 목록을 내보낼 때도 거르지만, 그때는
 * 조용히 빠질 뿐이라 만든 사람은 왜 앱에 안 보이는지 모른다. 저장할 때 막고 모자란 곳을 알려 준다.
 *
 * <p><b>지우기는 없다.</b> 고른 사람의 설정이 그 이름을 가리키므로 내리고 싶으면 published를 끈다.
 */
@RequiredArgsConstructor
public class ManageColorThemes {

    private final ColorThemeStore themes;
    private final ColorThemeChangeLog changeLog;

    public List<ManagedColorTheme> list() {
        return themes.findAll();
    }

    public ManagedColorTheme create(UUID adminId, ManagedColorTheme theme, String ip) {
        requireReadable(theme);
        if (!themes.insert(theme)) {
            throw new ColorThemeAlreadyExistsException(theme.theme().id());
        }
        changeLog.created(adminId, theme.theme().id(), ip);
        return theme;
    }

    public ManagedColorTheme edit(UUID adminId, ManagedColorTheme theme, String ip) {
        requireReadable(theme);
        if (!themes.update(theme)) {
            throw new ColorThemeNotFoundException(theme.theme().id());
        }
        changeLog.edited(adminId, theme.theme().id(), ip);
        return theme;
    }

    private static void requireReadable(ManagedColorTheme theme) {
        List<String> problems = ThemeContrast.problems(theme.theme().colors());
        if (!problems.isEmpty()) {
            throw new UnreadableColorThemeException(theme.theme().id(), problems);
        }
    }
}
