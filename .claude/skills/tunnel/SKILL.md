---
name: tunnel
description: 로컬 서버에 공개 https 주소를 붙인다. Slack처럼 http를 거부하는 제공자의 OAuth 콜백이나 webhook을 로컬에서 시험할 때 쓴다. cloudflared quick tunnel을 띄우고 .env를 맞춘 뒤, 끝나면 반드시 내린다.
---

Slack은 redirect URI에 **https만** 받는다(`http://localhost`도 거부). Webhook 수신 주소도 공개된
https여야 한다. 로컬 서버에 임시 https 주소를 붙여 이 둘을 시험한다.

## 1. cloudflared 준비

```bash
which cloudflared || brew install cloudflared
```

계정도 로그인도 필요 없다. quick tunnel은 무료다.

## 2. 터널 띄우기

서버가 8080에 떠 있어야 한다. 백그라운드로 띄우고 주소가 나올 때까지 기다린다.

```bash
S=<스크래치패드>
nohup cloudflared tunnel --url http://localhost:8080 > "$S/tunnel.log" 2>&1 &
for i in $(seq 1 30); do
  URL=$(grep -oE 'https://[a-z0-9-]+\.trycloudflare\.com' "$S/tunnel.log" | head -1)
  [ -n "$URL" ] && break
  sleep 1
done
echo "$URL"
```

주소를 못 받았으면 로그를 보고 원인을 말한다. 짐작으로 넘어가지 않는다.

## 3. 실제로 닿는지 확인

```bash
curl -s -m 10 "$URL/actuator/health"
```

`{"status":"UP"}`이 아니면 서버가 안 떠 있거나 터널이 아직 연결 중이다. 이 확인 없이 사용자에게
주소를 주지 않는다.

## 4. `.env` 맞추기

제공자별 redirect 변수에 **콜백 경로까지** 넣는다.

```bash
sed -i '' "s|^SLACK_REDIRECT_URI=.*|SLACK_REDIRECT_URI=$URL/v1/integrations/slack/callback|" .env
```

서버는 기동 시점에 이 값을 읽으므로 **재시작해야 반영된다.**

## 5. 사용자에게 알릴 것

- 이 주소를 제공자 콘솔의 Redirect URLs에 **철자 그대로** 등록해야 한다. 하나라도 다르면 거부된다.
- **주소는 터널을 내리면 사라진다.** 다시 띄우면 새 주소가 나오고 콘솔에 다시 등록해야 한다.
  자주 하게 되면 named tunnel(도메인 필요)이나 Tailscale Funnel로 고정 주소를 쓰자고 제안한다.

## 6. 끝나면 내린다

터널은 내가 띄운 자원이다. 시험이 끝나면 **반드시** 내리고, 내렸다고 말한다.

```bash
pkill -f "cloudflared tunnel --url"
```

`.env`의 redirect 값이 죽은 주소로 남아 있으면 다음 사람이 왜 안 되는지 모른다. 값을 비우거나
"이 주소는 이미 만료됐다"고 알린다.
