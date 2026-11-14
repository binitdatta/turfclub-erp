package com.rollingstone.turfclub.horse;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Turf Club Horse Registry service (port 8103). */
@SpringBootApplication(scanBasePackages = "com.rollingstone.turfclub")
@EntityScan(basePackages = "com.rollingstone.turfclub")
@EnableJpaRepositories(basePackages = "com.rollingstone.turfclub")
public class HorseServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(HorseServiceApplication.class, args);
    }
}
