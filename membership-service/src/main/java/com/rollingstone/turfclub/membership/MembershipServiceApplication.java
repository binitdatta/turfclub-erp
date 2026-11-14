package com.rollingstone.turfclub.membership;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Turf Club Membership service - plans, members, dependents, renewals (port 8108). */
@SpringBootApplication(scanBasePackages = "com.rollingstone.turfclub")
@EntityScan(basePackages = "com.rollingstone.turfclub")
@EnableJpaRepositories(basePackages = "com.rollingstone.turfclub")
public class MembershipServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(MembershipServiceApplication.class, args);
    }
}
