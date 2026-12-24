package com.dt08.banking.health;

import java.util.HashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/health")
public class DatabaseHealthController {

    private final JdbcTemplate jdbcTemplate;

    public DatabaseHealthController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/database")
    public ResponseEntity<Map<String, Object>> checkDatabase() {
        Map<String, Object> result = new HashMap<>();

        try {
            Integer check = jdbcTemplate.queryForObject("SELECT 1", Integer.class);

            if (check == null || check != 1) {
                throw new IllegalStateException("Database health check failed");
            }

            result.put("status", "CONNECTED");
            result.put("database", "H2");
            result.put("profile", "demo");

            return ResponseEntity.ok(result);

        } catch (Exception e) {
            result.put("status", "ERROR");
            result.put("database", "H2");
            result.put("message", "Khong the ket noi co so du lieu demo");

            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(result);
        }
    }
}