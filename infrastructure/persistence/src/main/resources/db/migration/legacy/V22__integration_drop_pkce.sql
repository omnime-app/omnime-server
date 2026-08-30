-- Webex authorize 문서가 규정하는 파라미터는 response_type, client_id, redirect_uri, scope, state
-- 다섯 개뿐이고 토큰 교환에도 code_verifier가 없다. 규정에 없는 값을 보내지 않기로 하면서 PKCE를
-- 걷어냈다. 컬럼을 남겨두면 무엇을 위한 것인지 아무도 답할 수 없는 자리가 된다.
ALTER TABLE integration_authorization_requests DROP COLUMN code_verifier;
