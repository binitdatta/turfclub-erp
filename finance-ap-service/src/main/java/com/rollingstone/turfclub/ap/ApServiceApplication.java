package com.rollingstone.turfclub.ap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Turf Club Accounts Payable service - supplier invoices, matching, payments, ageing (port 8112). */
@SpringBootApplication(scanBasePackages = "com.rollingstone.turfclub")
@EntityScan(basePackages = "com.rollingstone.turfclub")
@EnableJpaRepositories(basePackages = "com.rollingstone.turfclub")
public class ApServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ApServiceApplication.class, args);
    }
}
