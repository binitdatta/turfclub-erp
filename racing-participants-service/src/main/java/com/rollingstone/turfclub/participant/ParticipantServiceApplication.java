package com.rollingstone.turfclub.participant;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Turf Club Racing Participants service - jockeys, owners, trainers, officials (port 8104). */
@SpringBootApplication(scanBasePackages = "com.rollingstone.turfclub")
@EntityScan(basePackages = "com.rollingstone.turfclub")
@EnableJpaRepositories(basePackages = "com.rollingstone.turfclub")
public class ParticipantServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ParticipantServiceApplication.class, args);
    }
}
