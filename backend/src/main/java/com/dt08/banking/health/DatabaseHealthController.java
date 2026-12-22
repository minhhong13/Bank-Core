
package com.dt08.banking.health;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/health")
public class DatabaseHealthController {

    private static final Logger log = LoggerFactory.getLogger(DatabaseHealthController.class);

    private final JdbcTemplate jdbcTemplate;

    public DatabaseHealthController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/database")
    public ResponseEntity<Map<String, Object>> checkDatabase() {
        try {
            String sessionUser = jdbcTemplate.queryForObject(
                "SELECT SYS_CONTEXT('USERENV','SESSION_USER') FROM DUAL",
                String.class
            );

            String currentSchema = jdbcTemplate.queryForObject(
                "SELECT SYS_CONTEXT('USERENV','CURRENT_SCHEMA') FROM DUAL",
                String.class
            );

            List<String> accountTypes = jdbcTemplate.queryForList(
                "SELECT MA_LOAI FROM LOAI_TAI_KHOAN ORDER BY MA_LOAI",
                String.class
            );

            Map<String, Object> result = new HashMap<>();
            result.put("status", "CONNECTED");
            result.put("sessionUser", sessionUser);
            result.put("currentSchema", currentSchema);
            result.put("accountTypes", accountTypes);

            return ResponseEntity.ok(result);

        } catch (Exception e) {
            log.error("Loi khi kiem tra ket noi Oracle", e);
            Map<String, Object> result = new HashMap<>();
            result.put("status", "ERROR");
            result.put("message", "Không thể truy vấn cơ sở dữ liệu Oracle");

            return ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(result);
        }
    }
}
