-- 제공자가 준 이메일을 보관한다. 계정 병합에는 쓰지 않고(Apple은 프라이빗 릴레이 주소를 준다)
-- API 응답에도 넣지 않는다. 지원·문의 대응용 보관이다.
ALTER TABLE social_identities ADD COLUMN email VARCHAR(320);
