package com.jaeychoi.omnime.infrastructure.push;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.notification.DeviceToken;
import com.jaeychoi.omnime.domain.notification.DeviceTokenRepository;
import com.jaeychoi.omnime.domain.notification.PushProvider;

/** 어댑터가 무엇을 지웠는지만 본다. 등록 경로는 이 모듈의 관심사가 아니다. */
class RecordingDeviceTokenRepository implements DeviceTokenRepository {

    private final List<DeviceToken> devices = new ArrayList<>();
    private final List<String> removed = new ArrayList<>();

    void add(DeviceToken device) {
        devices.add(device);
    }

    List<String> removed() {
        return List.copyOf(removed);
    }

    @Override
    public DeviceToken register(DeviceToken deviceToken) {
        throw new UnsupportedOperationException("The APNs adapter never registers a device token");
    }

    @Override
    public void deleteAllByUserId(UUID userId) {
        throw new UnsupportedOperationException("The APNs adapter never clears an account");
    }

    @Override
    public List<DeviceToken> findAllByUserIdAndProvider(UUID userId, PushProvider provider) {
        return devices.stream()
                .filter(device -> device.userId().equals(userId) && device.provider() == provider)
                .toList();
    }

    @Override
    public void deleteByUserIdAndProviderAndToken(UUID userId, PushProvider provider, String token) {
        throw new UnsupportedOperationException("The APNs adapter does not know whose token it is");
    }

    @Override
    public void deleteByProviderAndToken(PushProvider provider, String token) {
        removed.add(token);
        devices.removeIf(
                device -> device.provider() == provider && device.token().equals(token));
    }
}
