package com.jaeychoi.omnime.domain.user.account;

import java.time.Clock;
import java.time.Instant;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 탈퇴 후 보관 기간이 끝난 계정을 남김없이 지운다. 익명화 뒤에도 남겨 둔 일정·메시지 기록이 이때 사라진다.
 *
 * <p><b>저장소의 파일을 먼저 지우고 행을 지운다.</b> 거꾸로 하면 행이 사라진 뒤에는 어느 파일이 그 계정의
 * 것인지 알 길이 없어 파일이 영영 남는다. 파일만 지워지고 행 삭제가 실패하면 다음 회차가 같은 계정을 다시
 * 집는다 — 이미 없는 파일을 지우는 것은 오류가 아니다.
 *
 * <p>보관 기간은 달력으로 센다({@link Period}). 3년을 1095일로 세면 윤년이 낀 기간에 하루 일찍 지운다.
 */
@Slf4j
@RequiredArgsConstructor
public class PurgeWithdrawnUsers {

    private final UserRepository users;
    private final WithdrawnUserFiles files;
    private final WithdrawnUserPurger purger;
    private final Period contentRetention;
    private final Clock clock;

    /** 보관 기간이 끝난 계정을 오래된 것부터 {@code batchSize}개까지 지우고, 지운 계정 수를 돌려준다. */
    public int purgeDue(int batchSize) {
        Instant cutoff =
                clock.instant().atOffset(ZoneOffset.UTC).minus(contentRetention).toInstant();
        int purged = 0;
        for (UUID userId : users.findAllWithdrawnBefore(cutoff, batchSize)) {
            try {
                files.deleteAll(userId);
                if (purger.purge(userId, cutoff)) {
                    purged++;
                }
            } catch (RuntimeException failure) {
                log.warn("withdrawn user was not purged: userId={} reason={}", userId, failure.toString());
            }
        }
        return purged;
    }
}
