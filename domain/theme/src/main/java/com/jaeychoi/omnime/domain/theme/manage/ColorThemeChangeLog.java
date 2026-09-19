package com.jaeychoi.omnime.domain.theme.manage;

import java.util.UUID;

/**
 * 누가 어느 테마를 만들거나 고쳤는지 남기는 자리. 모든 사용자의 화면 색이 바뀌는 일이라 기록이 남아야 한다.
 * 관리 콘솔의 감사 로그에 잇는 것은 조립하는 쪽이다.
 */
public interface ColorThemeChangeLog {

    void created(UUID adminId, String themeId, String ip);

    void edited(UUID adminId, String themeId, String ip);
}
