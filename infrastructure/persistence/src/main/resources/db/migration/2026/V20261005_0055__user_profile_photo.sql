-- 프로필 사진(기획 2026-10-04). 사용자가 올린 사진 자산 하나를 가리킨다.
--
-- 자산이 지워지면 사진만 빠진다(모임 대표 사진과 같다). 바꾸면 옛 자산은 앱 서버가 지우고, 탈퇴한 계정의 사진은 익명화할 때 지운다.
-- 로그인한 누구나 보는 사진이라 관계 확인은 없다 — 탈퇴한 사람의 사진만 읽는 쪽이 deleted_at으로 가린다.
ALTER TABLE users
    ADD COLUMN profile_photo_asset_id UUID REFERENCES assets (id) ON DELETE SET NULL;
