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
resource "google_compute_firewall" "deny_dev_to_prod" {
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
