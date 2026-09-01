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

# IAP가 SSH를 넘겨주는 대역. 이 규칙 하나로 bastion이 필요 없어지고, 22번 포트가 인터넷에
# 열리지도 않는다. 대역은 구글이 고정으로 쓰는 값이다.
resource "google_compute_firewall" "iap_ssh" {
  name          = "${var.name}-allow-iap-ssh"
  network       = google_compute_network.this.name
  source_ranges = ["35.235.240.0/20"]
  target_tags   = keys(var.subnets)

  allow {
    protocol = "tcp"
    ports    = ["22"]
  }
}

resource "google_compute_firewall" "prod_https" {
  name          = "${var.name}-allow-prod-https"
  network       = google_compute_network.this.name
  source_ranges = ["0.0.0.0/0"]
  target_tags   = ["prod"]

  allow {
    protocol = "tcp"
    ports    = ["80", "443"]
  }
}

# dev는 인터넷에 열지 않는다. 80을 함께 여는 이유는 Let's Encrypt의 HTTP-01 검증 때문인데,
# 그것도 내 주소에서만 닿으면 되므로 인증서는 DNS-01로 받거나 발급할 때만 잠깐 연다.
resource "google_compute_firewall" "dev_https" {
  name          = "${var.name}-allow-dev-https"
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
  target_tags = ["prod"]

  deny {
    protocol = "all"
  }
}
