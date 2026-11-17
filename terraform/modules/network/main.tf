# dev와 prod가 같은 VPC를 쓰고 서브넷으로 나뉜다. VPC를 둘로 나누면 관리할 것이 두 배가 되는데,
# 이 규모에서 그만큼의 격리가 필요하지 않다 — 필요한 격리는 방화벽이 준다.

resource "google_compute_network" "this" {
  name = var.name

  # 자동 서브넷은 모든 리전에 대역을 깔고 default-allow-internal을 함께 만든다. 그 규칙 하나가
  # dev에서 prod로 가는 길을 열어 두므로 쓰지 않는다.
  auto_create_subnetworks = false
}

resource "google_compute_subnetwork" "this" {
  for_each = var.subnets

  name          = "${var.name}-${each.key}"
  network       = google_compute_network.this.id
  region        = var.region
  ip_cidr_range = each.value

  # 외부 IP가 없는 VM도 구글 API(Secret Manager, Cloud Logging)에는 닿게 한다. **무료이고 NAT를
  # 거치지 않는다** — 켜 두지 않으면 그 트래픽까지 NAT의 데이터 처리 요금을 문다.
  private_ip_google_access = true
}

# 외부 IP가 없는 VM이 바깥으로 나가는 유일한 길.
#
# **필요한 이유는 인바운드가 아니라 아웃바운드다.** app은 OpenRouter·APNs·소셜 로그인 토큰
# 엔드포인트를 부르고, 세 대 모두 apt와 docker pull을 해야 한다. 주소를 떼면 들어오는 길만 막히는
# 것이 아니라 나가는 길도 함께 막힌다.
#
# 외부 IP를 가진 VM(nginx)은 이 길을 쓰지 않는다. 자기 주소로 직접 나간다.
resource "google_compute_router" "nat" {
  name    = "${var.name}-router"
  network = google_compute_network.this.id
  region  = var.region
}

resource "google_compute_router_nat" "this" {
  name   = "${var.name}-nat"
  router = google_compute_router.nat.name
  region = var.region

  # 주소를 구글이 알아서 잡는다. 고정 주소를 쥐어 주는 것은 나가는 IP를 상대가 화이트리스트에
  # 넣어야 할 때인데, 지금 그런 상대가 없다.
  nat_ip_allocate_option             = "AUTO_ONLY"
  source_subnetwork_ip_ranges_to_nat = "ALL_SUBNETWORKS_ALL_IP_RANGES"

  # 성공까지 남기면 로그가 곧 비용이 된다. 나가지 못한 것만 남긴다 — 알고 싶은 것은 그쪽이다.
  log_config {
    enable = true
    filter = "ERRORS_ONLY"
  }
}

# **이 규칙 하나가 bastion을 대신한다.** 35.235.240.0/20은 IAP가 TCP를 넘겨주는 고정 대역이고,
# 여기 열린 포트는 인터넷이 아니라 IAP 터널에서만 닿는다. 누가 터널을 열 수 있는지는 방화벽이 아니라
# IAM(roles/iap.tunnelResourceAccessor)이 정한다 — 그래서 22번을 세상에 열지 않고도 SSH가 되고,
# psql·redis-cli도 같은 터널로 붙는다.
#
#   gcloud compute ssh omnime-prod-app --tunnel-through-iap
#   gcloud compute start-iap-tunnel omnime-prod-db 5432 --local-host-port=localhost:5432
#
# 대상 태그를 두지 않아 이 VPC의 모든 인스턴스에 걸린다. 역할마다 다시 적으면 새 역할을 만들 때
# 빠뜨리고, 빠뜨린 증상은 "그 기계에만 못 들어간다"라 한참 뒤에 발견된다.
resource "google_compute_firewall" "iap" {
  name          = "${var.name}-allow-iap"
  network       = google_compute_network.this.name
  source_ranges = ["35.235.240.0/20"]

  allow {
    protocol = "tcp"
    ports    = var.iap_ports
  }
}

# 인터넷이 직접 닿는 유일한 자리. 여기서 TLS가 끝나고, 뒤로는 전부 사설 주소로만 간다.
resource "google_compute_firewall" "internet_to_edge" {
  name          = "${var.name}-allow-internet-to-edge"
  network       = google_compute_network.this.name
  source_ranges = ["0.0.0.0/0"]
  target_tags   = ["nginx"]

  allow {
    protocol = "tcp"
    # 80을 함께 여는 이유는 Let's Encrypt의 HTTP-01 검증과 https 리다이렉트 때문이다.
    ports = ["80", "443"]
  }
}

# 운영자 기기가 붙는 WireGuard 터널(deploy/nginx/wireguard). /admin은 이 터널로 온 요청만 연다.
#
# **세상에 열어도 되는 이유**: WireGuard는 등록된 열쇠로 서명되지 않은 패킷에 아무 답도 하지 않는다.
# 바깥에서는 열려 있는지조차 보이지 않고, 비밀번호를 맞춰 볼 자리도 없다. 출발지를 좁히지 않는 것은
# 운영자의 폰이 이동통신·와이파이를 오가며 주소가 바뀌기 때문이다.
resource "google_compute_firewall" "internet_to_operator_tunnel" {
  name          = "${var.name}-allow-operator-tunnel"
  network       = google_compute_network.this.name
  source_ranges = ["0.0.0.0/0"]
  target_tags   = ["nginx"]

  allow {
    protocol = "udp"
    ports    = ["51820"]
  }
}

# 서버를 옮기는 동안만 여는 터널(deploy/migration/tunnel.sh, wg1). **새 쪽 nginx가 중계가 되어** 옛·새 db·redis가
# 밖에서 안으로 붙는다. 옛 쪽 기계들은 Cloud NAT 뒤라 출발 주소를 미리 알 수 없어 출발지를 좁히지 않는다 —
# 운영자 터널과 같은 이유로, 등록된 열쇠가 아니면 WireGuard는 아무 답도 하지 않는다.
#
# 평소에는 없다. 이관하는 동안 새 쪽에서만 `-var migration_tunnel=true`로 apply하고, 끝나면 false로 되돌려 닫는다.
resource "google_compute_firewall" "migration_tunnel" {
  count = var.migration_tunnel ? 1 : 0

  name          = "${var.name}-allow-migration-tunnel"
  network       = google_compute_network.this.name
  source_ranges = ["0.0.0.0/0"]
  target_tags   = ["nginx"]

  allow {
    protocol = "udp"
    ports    = ["51821"]
  }
}

# 역할 사이의 길. **출발지를 대역이 아니라 태그로 적는다** — 서브넷 하나를 통째로 허용하면 그 안의
# 아무 기계나 DB에 닿게 되고, 나중에 VM을 하나 더 넣는 날 그 사실을 아무도 다시 보지 않는다.
resource "google_compute_firewall" "between_roles" {
  for_each = var.role_paths

  name        = "${var.name}-allow-${each.key}"
  network     = google_compute_network.this.name
  source_tags = [each.value.from]
  target_tags = [each.value.to]

  allow {
    protocol = "tcp"
    ports    = [tostring(each.value.port)]
  }
}

# dev는 인터넷에 열지 않는다. 비워 두면 아무도 닿지 못하고, 그것이 0.0.0.0/0보다 안전한 기본값이다.
resource "google_compute_firewall" "dev" {
  count = length(var.dev_allowed_cidrs) > 0 ? 1 : 0

  name          = "${var.name}-allow-dev"
  network       = google_compute_network.this.name
  source_ranges = var.dev_allowed_cidrs
  target_tags   = ["dev"]

  allow {
    protocol = "tcp"
    ports    = ["80", "443"]
  }
}

# 커스텀 VPC에는 내부 통신을 여는 기본 규칙이 없어서 dev는 이미 prod에 닿지 못한다. 그럼에도
# 명시적으로 막아 두는 이유는, 나중에 누군가 "내부는 열어두자"며 넓은 allow를 하나 넣었을 때
# 이 규칙이 더 높은 우선순위로 남아 있어야 하기 때문이다.
#
# dev 서브넷이 없으면 만들지 않는다. 가리킬 대상이 없는 규칙은 읽는 사람에게 "dev가 어딘가 있다"고
# 잘못 말한다.
resource "google_compute_firewall" "deny_dev_to_prod" {
  count = contains(keys(var.subnets), "dev") ? 1 : 0

  name        = "${var.name}-deny-dev-to-prod"
  network     = google_compute_network.this.name
  priority    = 900
  direction   = "INGRESS"
  source_tags = ["dev"]
  target_tags = ["nginx", "app", "db", "redis"]

  deny {
    protocol = "all"
  }
}
