output "instance_name" {
  value = google_compute_instance.this.name
}

output "external_ip" {
  value = google_compute_instance.this.network_interface[0].access_config[0].nat_ip
}

output "service_account_email" {
  value = google_service_account.this.email
}
