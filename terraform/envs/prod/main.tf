# shared가 만든 네트워크를 이름으로 찾는다. remote_state로 엮지 않는 이유는 그렇게 하면
# prod가 shared의 state 파일 위치까지 알아야 하기 때문이다.
data "google_compute_subnetwork" "prod" {
  name   = "omnime-prod"
  region = var.region
}

module "instance" {
  source = "../../modules/app-instance"

  name         = "omnime-prod"
  zone         = var.zone
  subnet_id    = data.google_compute_subnetwork.prod.id
  tags         = ["prod"]
  machine_type = var.machine_type

  # 무료 티어 30GB를 dev와 나눈다.
  boot_disk_gb = 10
  data_disk_gb = 10

  deletion_protection = true
}

variable "zone" {
  type    = string
  default = "us-central1-a"
}

# 2GB로 시작한다. 못 버티면 e2-medium으로 한 줄 바꾸고 apply하면 재부팅으로 끝난다 —
# 작게 시작하는 대가가 거의 없다.
variable "machine_type" {
  type    = string
  default = "e2-small"
}

output "external_ip" { value = module.instance.external_ip }
