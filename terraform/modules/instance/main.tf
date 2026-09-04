# 역할 하나가 VM 한 대다. nginx·app·db·redis가 모두 이 모듈을 쓰고, 다른 것은 사양·디스크·태그뿐이다.
#
# **역할이 곧 네트워크 태그다.** 방화벽은 서브넷이 아니라 이 태그로 길을 낸다 — "누가 누구에게
# 닿는가"를 대역이 아니라 이름으로 적어 두면, VM을 옮기거나 늘려도 규칙이 그대로 산다.

resource "google_service_account" "this" {
  account_id   = "${var.name}-sa"
  display_name = var.name
}

# 이 VM만 쓸 예약 주소. DNS가 가리키는 곳은 VM보다 오래 살아야 하므로 인스턴스를 갈아끼워도 주소가
# 유지되어야 한다. 나머지 역할은 임시 주소면 충분하다 — 바깥에서 이름으로 찾을 일이 없다.
resource "google_compute_address" "external" {
  count = var.external_address == "static" ? 1 : 0

  name         = "${var.name}-ip"
  region       = var.region
  address_type = "EXTERNAL"
}

# 부팅 디스크와 데이터를 나눈다. VM을 갈아끼우는 일(사양 변경, 이미지 교체)이 DB를 지우는 일이
# 되어서는 안 된다.
#
# **크기를 0으로 두면 만들지 않는다.** 상태가 없는 역할에까지 붙이면 지울 수 없는 디스크만 늘어난다 —
# 아래 prevent_destroy 때문에 한 번 만든 것은 코드를 고치기 전에는 사라지지 않는다.
resource "google_compute_disk" "data" {
  count = var.data_disk_gb > 0 ? 1 : 0

  name = "${var.name}-data"
  type = var.disk_type
  size = var.data_disk_gb
  zone = var.zone

  # 실수로 destroy가 DB를 가져가는 일을 막는 유일한 장치다.
  lifecycle {
    prevent_destroy = true
  }
}

resource "google_compute_instance" "this" {
  name         = var.name
  machine_type = var.machine_type
  zone         = var.zone
  tags         = concat([var.role], var.extra_tags)

  # 사양을 바꾸려면 인스턴스가 멈춰야 한다. 이것이 없으면 machine_type 한 줄 수정이 apply 실패가 된다.
  allow_stopping_for_update = true
  deletion_protection       = var.deletion_protection

  boot_disk {
    initialize_params {
      type  = var.disk_type
      size  = var.boot_disk_gb
      image = var.image
    }
  }

  dynamic "attached_disk" {
    for_each = google_compute_disk.data

    content {
      source = attached_disk.value.id
      # startup 스크립트가 /dev/disk/by-id/google-data로 찾는다. 이름이 바뀌면 마운트가 조용히 실패한다.
      device_name = "data"
    }
  }

  network_interface {
    subnetwork = var.subnet_id

    # **주소를 두지 않는 것이 기본이다.** 나가는 길은 Cloud NAT가 준다. 주소가 필요한 것은 바깥에서
    # 이름으로 찾아와야 하는 역할뿐이고, 지금은 nginx 하나다.
    dynamic "access_config" {
      for_each = var.external_address == "none" ? [] : [1]

      content {
        nat_ip = var.external_address == "static" ? google_compute_address.external[0].address : null
      }
    }
  }

  service_account {
    email = google_service_account.this.email
    # 권한은 스코프가 아니라 IAM으로 준다. 스코프를 좁혀 두면 IAM을 고쳐도 반영되지 않아, 권한이 왜
    # 없는지 두 곳을 봐야 한다.
    scopes = ["cloud-platform"]
  }

  metadata = {
    # IAP로 SSH하려면 켜져 있어야 한다.
    enable-oslogin = "TRUE"
    # startup 스크립트가 무엇을 세울지 여기서 읽는다. 스크립트를 역할마다 복사하지 않는 이유다.
    role           = var.role
    startup-script = var.startup_script

    # 계정 이름만 둔다. 토큰을 여기 두면 프로젝트를 볼 수 있는 사람 전부가 읽는다 —
    # 메타데이터는 비밀을 두는 자리가 아니다.
    dockerhub-username = var.dockerhub_username
    swap-gb            = tostring(var.swap_gb)
  }
}
