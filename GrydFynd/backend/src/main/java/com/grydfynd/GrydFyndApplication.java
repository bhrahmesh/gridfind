package com.grydfynd;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * GrydFynd — Smart Turf Booking & Management System
 *
 * <p>Entry point for the modular monolith backend.
 *
 * <p>Architecture: Modular Monolith
 * <ul>
 *   <li>All critical business logic runs inside this JVM.</li>
 *   <li>PostgreSQL is the authoritative source of truth for all booking inventory.</li>
 *   <li>Future modules (auth, booking, payment, venue) will be added as packages
 *       under com.grydfynd, each with their own domain model, service, and controller.</li>
 * </ul>
 */
@SpringBootApplication
@EnableScheduling
public class GrydFyndApplication {

    private static final Logger log = LoggerFactory.getLogger(GrydFyndApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(GrydFyndApplication.class, args);
        log.info("==========================================================");
        log.info("  GrydFynd backend started successfully");
        log.info("  Health: http://localhost:8080/api/v1/health");
        log.info("  Actuator: http://localhost:8080/actuator/health");
        log.info("==========================================================");
    }
}
