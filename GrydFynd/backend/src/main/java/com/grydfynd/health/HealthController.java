package com.grydfynd.health;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Public health check endpoint.
 *
 * <p>Used by:
 * <ul>
 *   <li>The Next.js frontend to verify backend connectivity.</li>
 *   <li>Docker health checks.</li>
 *   <li>Load balancers and monitoring tools.</li>
 * </ul>
 *
 * <p>This controller must remain lightweight. No business logic lives here.
 * For deep infrastructure health (DB, Redis, RabbitMQ), use the Spring Actuator
 * endpoint at /actuator/health.
 */
@RestController
@RequestMapping("/api/v1")
public class HealthController {

    private static final Logger log = LoggerFactory.getLogger(HealthController.class);

    /**
     * Returns a simple UP status confirming the backend is reachable.
     *
     * <p>GET /api/v1/health
     * <pre>
     * {
     *   "status": "UP",
     *   "service": "grydfynd-backend"
     * }
     * </pre>
     */
    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        log.debug("Health check requested");
        Map<String, String> response = new LinkedHashMap<>();
        response.put("status", "UP");
        response.put("service", "grydfynd-backend");
        return ResponseEntity.ok(response);
    }
}
