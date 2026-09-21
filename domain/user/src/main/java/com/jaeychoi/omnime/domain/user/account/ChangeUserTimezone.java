package com.jaeychoi.omnime.domain.user.account;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 이 사람의 시간대를 바꾼다.
 *
 * <p><b>이 값은 AI가 "내일 3시"를 푸는 기준 달력이다</b>({@code UserTimezoneResolver}). 가입할 때
 * 기기에서 한 번 받아 두는데, 그 뒤로 바꾸는 길이 없으면 출장 중에 가입한 사람은 돌아와서도 그 나라
 * 달력으로 일정이 잡힌다.
 */
@RequiredArgsConstructor
public class ChangeUserTimezone {

    private final UserRepository users;

    /** 같은 값이면 쓰지 않는다. 앱이 앞으로 나올 때마다 보내므로 대부분의 호출이 이쪽이다. */
    public UserProfile changeTimezone(UUID userId, String timezone) {
        ZoneId requested = parse(timezone);
        User user = users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));

        User saved = user.timezone().equals(requested) ? user : users.save(user.withTimezone(requested));
        return UserProfile.of(saved, users.findIdentityByUserId(userId).orElse(null));
    }

    private static ZoneId parse(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            throw new UnknownTimezoneException(timezone);
        }
        try {
            return ZoneId.of(timezone);
        } catch (DateTimeException e) {
            throw new UnknownTimezoneException(timezone);
        }
    }
}
