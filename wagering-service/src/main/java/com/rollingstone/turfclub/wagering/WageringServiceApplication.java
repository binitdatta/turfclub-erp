package com.rollingstone.turfclub.wagering;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Turf Club Wagering service - pari-mutuel pools, tickets, settlement and dividends (port 8106). */
@SpringBootApplication(scanBasePackages = "com.rollingstone.turfclub")
@EntityScan(basePackages = "com.rollingstone.turfclub")
@EnableJpaRepositories(basePackages = "com.rollingstone.turfclub")
public class WageringServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(WageringServiceApplication.class, args);
    }
}
