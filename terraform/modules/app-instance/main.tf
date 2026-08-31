# dev와 prod가 같은 모듈을 쓴다. 다른 것은 사양·태그·디스크 크기뿐이고, 그 차이를 변수로 두면
# "dev에서는 되는데 prod에서는 안 된다"가 설정 차이 때문일 일이 없다.

resource "google_service_account" "this" {
  account_id   = "${var.name}-sa"
  display_name = "${var.name} instance"
}

# 부팅 디스크와 데이터를 나눈다. VM을 갈아끼우는 일(사양 변경, 이미지 교체)이 DB를 지우는 일이
# 되어서는 안 된다.
resource "google_compute_disk" "data" {
  name = "${var.name}-data"
  type = "pd-standard"
  size = var.data_disk_gb
  zone = var.zone

  lifecycle {
    prevent_destroy = true
  }
}

resource "google_compute_instance" "this" {
  name         = var.name
  machine_type = var.machine_type
  zone         = var.zone
  tags         = var.tags

  # 사양을 바꾸려면 인스턴스가 멈춰야 한다. 이것이 없으면 machine_type 한 줄 수정이 apply 실패가 된다.
  allow_stopping_for_update = true
  deletion_protection       = var.deletion_protection

  boot_disk {
    initialize_params {
      # 무료 티어가 pd-standard 30GB까지다. balanced나 SSD로 바꾸면 그 순간부터 과금된다.
      type  = "pd-standard"
      size  = var.boot_disk_gb
      image = var.image
    }
  }

  attached_disk {
    source      = google_compute_disk.data.id
    device_name = "data"
  }

  network_interface {
    subnetwork = var.subnet_id

    # 외부 IP를 직접 붙인다. Cloud NAT는 게이트웨이가 외부 IP를 따로 물어서, 이 규모(2~3대)에서는
    # VM마다 IP를 붙이는 쪽이 싸다. nat_ip를 비우면 임시 IP라 인스턴스를 멈추면 과금도 멈춘다.
    access_config {}
  }

  service_account {
    email  = google_service_account.this.email
    scopes = ["cloud-platform"]
  }

  metadata = {
    # IAP로 SSH하려면 켜져 있어야 한다.
    enable-oslogin = "TRUE"
    startup-script = file("${path.module}/../../scripts/startup.sh")
  }
}
