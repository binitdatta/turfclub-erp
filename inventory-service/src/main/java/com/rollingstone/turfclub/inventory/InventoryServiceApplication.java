package com.rollingstone.turfclub.inventory;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** Turf Club Inventory service - items, locations, lots, stock movements (port 8110). */
@SpringBootApplication(scanBasePackages = "com.rollingstone.turfclub")
@EntityScan(basePackages = "com.rollingstone.turfclub")
@EnableJpaRepositories(basePackages = "com.rollingstone.turfclub")
public class InventoryServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(InventoryServiceApplication.class, args);
    }
}
