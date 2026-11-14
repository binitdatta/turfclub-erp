package com.rollingstone.turfclub.racing;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Turf Club Race Operations service - meetings, races, entries, officials, results (port 8105). */
@SpringBootApplication(scanBasePackages = "com.rollingstone.turfclub")
@EntityScan(basePackages = "com.rollingstone.turfclub")
@EnableJpaRepositories(basePackages = "com.rollingstone.turfclub")
public class RacingServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(RacingServiceApplication.class, args);
    }
}
