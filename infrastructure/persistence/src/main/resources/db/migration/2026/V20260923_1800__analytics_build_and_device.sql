-- 이벤트를 보낸 빌드 번호와 기기 종류.
--
-- 같은 버전을 빌드만 바꿔 다시 올리는 일이 있어 app_version만으로는 어느 빌드의 숫자인지 가릴 수 없다.
-- 아이패드의 넓은 화면은 계측이 따로 갈라지므로 지표를 phone·pad로 나눠 볼 수 있어야 한다.
--
-- 둘 다 비어 있을 수 있다. 이 값을 보내기 전 빌드의 이벤트가 이미 쌓여 있고, 그 빌드는 앞으로도 온다.
-- 채워 넣지 않는다 — 모르는 것을 phone으로 적으면 아이패드가 폰으로 섞인다.
ALTER TABLE analytics_events
    ADD COLUMN app_build    VARCHAR(32),
    ADD COLUMN device_class VARCHAR(16);
