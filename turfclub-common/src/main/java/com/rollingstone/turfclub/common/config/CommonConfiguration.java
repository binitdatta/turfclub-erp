package com.rollingstone.turfclub.common.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Picked up by component scanning of "com.rollingstone.turfclub" in every service.
 * Loads the shared module registry (navigation) defaults from the common jar;
 * any service can override a value in its own application.yml or via environment variables.
 */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(TurfClubProperties.class)
@PropertySource("classpath:turfclub-defaults.properties")
public class CommonConfiguration {
}
