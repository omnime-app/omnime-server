package com.jaeychoi.omnime.domain.appversion;

import java.util.UUID;

/** 누가 버전 정책을 바꿨는지 남기는 자리. 최소를 올리면 그보다 낮은 앱이 모두 막히는 일이라 기록이 남아야 한다. */
public interface AppVersionPolicyChangeLog {

    void edited(UUID adminId, String platform, String ip);
}
