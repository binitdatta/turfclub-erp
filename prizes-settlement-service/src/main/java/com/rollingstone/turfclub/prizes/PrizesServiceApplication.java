package com.rollingstone.turfclub.prizes;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Turf Club Prizes &amp; Settlement service - prize schedules, prize money awards, ticket payouts (port 8107). */
@SpringBootApplication(scanBasePackages = "com.rollingstone.turfclub")
@EntityScan(basePackages = "com.rollingstone.turfclub")
@EnableJpaRepositories(basePackages = "com.rollingstone.turfclub")
public class PrizesServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PrizesServiceApplication.class, args);
    }
}
