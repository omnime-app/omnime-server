output "name" { value = google_compute_instance.this.name }

output "internal_ip" { value = google_compute_instance.this.network_interface[0].network_ip }

# 주소가 없는 역할이 대부분이다. 없으면 null이고, 그것이 이 모듈에서 정상이다.
output "external_ip" {
  value = try(google_compute_instance.this.network_interface[0].access_config[0].nat_ip, null)
}

# 환경이 이 계정에 IAM 역할을 준다. 모듈이 직접 주지 않는 이유는 무엇을 읽어야 하는지가 역할이
# 아니라 환경의 사정이기 때문이다 — dev와 prod가 같은 저장소를 볼 이유가 없다.
output "service_account_email" { value = google_service_account.this.email }
