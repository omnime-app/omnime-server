-- 네이버 밴드를 연동하기 목록에 둔다. 밴드는 채팅이 아니라 게시글만 읽을 수 있고 새 글을 알려 주는 푸시가 없어,
-- 서버가 요금제 간격마다 고른 밴드의 새 글을 가져온다. 연동 하나는 사람 하나다(토큰이 그 사람이 가입한 밴드 전부에 통한다).
--
-- available은 끈 채로 둔다. 밴드 개발자 센터의 서비스 심사가 끝나 client id·secret이 생기면
-- 자격 증명 → NAVER_BAND_ENABLED → available 순서로 켠다(.claude/rules/integrations.md).
INSERT INTO integration_providers (provider_key, display_name, kind, available, sort_order, requirement_notice) VALUES
    ('naver-band', '네이버 밴드', 'MESSENGER', FALSE, 3, '게시글 본문만 읽음');
