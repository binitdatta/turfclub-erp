package com.rollingstone.turfclub.hospitality;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Turf Club Hospitality service - outlets, reservations, POS orders, club events (port 8109). */
@SpringBootApplication(scanBasePackages = "com.rollingstone.turfclub")
@EntityScan(basePackages = "com.rollingstone.turfclub")
@EnableJpaRepositories(basePackages = "com.rollingstone.turfclub")
public class HospitalityServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(HospitalityServiceApplication.class, args);
    }
}
