-- 회원 탈퇴는 users 행 삭제 한 번으로 그 사용자가 소유한 데이터를 전부 지워야 한다.
-- 애플리케이션이 매번 자식 테이블을 나열해 순서대로 지우게 하면, schedules/assets는 이 저장소에
-- 아직 영속화 코드조차 없어서(엔티티 없음) 애플리케이션 쪽에서 지울 방법이 없다. FK에
-- ON DELETE CASCADE를 걸어 DB가 원자적으로 정리하게 한다.
ALTER TABLE schedules DROP CONSTRAINT schedules_user_id_fkey;
ALTER TABLE schedules ADD CONSTRAINT schedules_user_id_fkey
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE assets DROP CONSTRAINT assets_user_id_fkey;
ALTER TABLE assets ADD CONSTRAINT assets_user_id_fkey
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE interpretations DROP CONSTRAINT interpretations_user_id_fkey;
ALTER TABLE interpretations ADD CONSTRAINT interpretations_user_id_fkey
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE;

ALTER TABLE social_identities DROP CONSTRAINT social_identities_user_id_fkey;
ALTER TABLE social_identities ADD CONSTRAINT social_identities_user_id_fkey
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE;
