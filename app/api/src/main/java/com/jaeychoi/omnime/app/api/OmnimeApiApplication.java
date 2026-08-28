package com.jaeychoi.omnime.app.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "com.jaeychoi.omnime")
public class OmnimeApiApplication {
    public static void main(String[] args) {
        SpringApplication.run(OmnimeApiApplication.class, args);
    }
}
