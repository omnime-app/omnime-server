# dev는 한 대에 다 얹는다. prod처럼 나누면 놀고 있는 VM이 넷이 되는데, dev에서 확인하는 것은 역할
# 사이의 방화벽이 아니라 앱이 도는지 여부다.

data "google_compute_subnetwork" "dev" {
  name   = "omnime-dev"
  region = var.region
}

module "instance" {
  source = "../../modules/instance"

  name      = "omnime-dev"
  role      = "dev"
  zone      = var.zone
  region    = var.region
  subnet_id = data.google_compute_subnetwork.dev.id

  machine_type       = var.machine_type
  data_disk_gb       = 10
  startup_script     = file("${path.module}/../../scripts/startup.sh")
  dockerhub_username = var.dockerhub_username

  # dev는 언제든 지웠다 다시 만든다. 데이터 디스크는 그래도 prevent_destroy가 붙어 있으므로,
  # 정말 지우려면 모듈 코드를 먼저 고쳐야 한다.
  deletion_protection = false
}

resource "google_project_iam_member" "instance" {
  for_each = toset(["roles/logging.logWriter", "roles/monitoring.metricWriter"])

  project = var.project_id
  role    = each.value
  member  = "serviceAccount:${module.instance.service_account_email}"
}

resource "google_secret_manager_secret_iam_member" "dockerhub" {
  project   = var.project_id
  secret_id = "dockerhub-token"
  role      = "roles/secretmanager.secretAccessor"
  member    = "serviceAccount:${module.instance.service_account_email}"
}

variable "zone" {
  type    = string
  default = "asia-northeast3-a"
}

variable "dockerhub_username" {
  type    = string
  default = ""
}

# dev는 한 대에 전부 얹으므로 prod의 app 한 대보다 커야 한다.
variable "machine_type" {
  type    = string
  default = "e2-medium"
}

# 쓰지 않을 때 멈춘다. 멈춘 VM은 디스크값만 낸다.
#   gcloud compute instances stop omnime-dev --zone asia-northeast3-a
output "external_ip" { value = module.instance.external_ip }
