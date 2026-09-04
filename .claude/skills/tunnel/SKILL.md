---
name: tunnel
description: 로컬 서버에 공개 https 주소를 붙인다. Slack처럼 http를 거부하는 제공자의 OAuth 콜백이나 webhook을 로컬에서 시험할 때 쓴다. Tailscale Funnel로 고정 주소를 열고 .env를 맞춘 뒤, 끝나면 내린다.
---

Slack은 redirect URI에 **https만** 받는다(`http://localhost`도 거부). Webhook 수신 주소도 공개된
https여야 한다. 로컬 서버에 공개 https 주소를 붙여 이 둘을 시험한다.

Tailscale Funnel을 쓴다. **주소가 고정**이라 제공자 콘솔에 redirect URI를 한 번만 등록하면 된다.
(예전에 쓰던 cloudflared quick tunnel은 띄울 때마다 주소가 바뀌어 매번 재등록해야 했다.)

## 1. 준비 확인

```bash
tailscale status --json | jq -r '.BackendState, .CertDomains[]'
```

`Running`과 인증서 도메인(`<호스트>.<tailnet>.ts.net`)이 나와야 한다. 안 나오면 사용자에게
`tailscale up` 또는 관리 콘솔에서 HTTPS Certificates 활성화가 필요하다고 알린다. 짐작으로 넘어가지 않는다.

주소는 아래로 얻는다. 이 값을 이후 단계에서 `$URL`로 쓴다.

```bash
URL="https://$(tailscale status --json | jq -r '.Self.DNSName' | sed 's/\.$//')"
echo "$URL"
```

## 2. Funnel 켜기

서버가 8080에 떠 있어야 한다.

```bash
tailscale funnel --bg 8080
```

**이 명령은 에이전트가 직접 실행하지 못할 수 있다**(공개 인터넷 노출이라 권한 분류기가 막는다).
막히면 사용자에게 `! tailscale funnel --bg 8080`을 실행해 달라고 요청한다.

tailnet ACL에 `funnel` 속성이 없으면 활성화 링크를 출력한다. 사용자가 승인한 뒤 다시 실행한다.

설정은 재부팅해도 남는다. 이미 켜져 있는지는 `tailscale funnel status`로 확인한다.

## 3. 실제로 닿는지 확인

```bash
curl -s -m 10 "$URL/actuator/health"
```

`{"status":"UP"}`이 아니면 서버가 안 떠 있거나 Funnel이 꺼져 있다. 이 확인 없이 사용자에게
주소를 주지 않는다.

## 4. `.env` 맞추기

**주소 하나만 준다.** 콜백은 `<주소>/v1/integrations/{providerKey}/callback`으로 설정이 유도하므로
제공자별 변수를 따로 맞추지 않는다.

```bash
grep -q '^INTEGRATION_PUBLIC_BASE_URL=' .env \
  && sed -i '' "s|^INTEGRATION_PUBLIC_BASE_URL=.*|INTEGRATION_PUBLIC_BASE_URL=$URL|" .env \
  || echo "INTEGRATION_PUBLIC_BASE_URL=$URL" >> .env
```

**끝에 슬래시를 붙이지 않는다.** 유도가 문자열을 이어 붙이므로 경로가 `//v1/...`이 된다.

서버는 기동 시점에 이 값을 읽으므로 **재시작해야 반영된다.**

## 5. 사용자에게 알릴 것

- 이 주소를 제공자 콘솔의 Redirect URLs에 **철자 그대로** 등록해야 한다. 하나라도 다르면 거부된다.
  주소가 고정이므로 등록은 한 번이면 된다.
- **Funnel은 tailnet 내부가 아니라 공개 인터넷에 열린다.** 인증이 없는 엔드포인트는 누구나 접근할 수 있다.
- 맥이 꺼지거나 절전이면 주소가 죽는다. 주소 자체는 사라지지 않고 다시 켜면 그대로 살아난다.

## 6. 끝나면 내린다

시험이 끝나면 공개 노출을 **닫고**, 닫았다고 말한다.

```bash
tailscale funnel --https=443 off
```

이것도 막히면 사용자에게 `!` 실행을 요청한다. `.env`의 redirect 값은 주소가 고정이라 그대로 둬도 된다.
