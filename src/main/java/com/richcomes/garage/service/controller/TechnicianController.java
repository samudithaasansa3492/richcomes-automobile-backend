package com.richcomes.garage.service.controller;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TechnicianController {
    private final JdbcTemplate jdbc;

    public TechnicianController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Technician(UUID id, String employeeCode, String firstName, String lastName) {}

    // Job assignment needs a directory, without access to employee records or pay.
    @GetMapping("/api/service-jobs/technicians")
    public List<Technician> technicians() {
        return jdbc.query("""
                SELECT id, employee_code, first_name, last_name FROM garage.employees
                WHERE active AND position = 'TECHNICIAN' ORDER BY first_name, last_name, employee_code
                """, (row, index) -> new Technician(row.getObject(1, UUID.class), row.getString(2),
                        row.getString(3), row.getString(4)));
    }
}
