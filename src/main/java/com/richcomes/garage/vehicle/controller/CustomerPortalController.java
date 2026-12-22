package com.richcomes.garage.vehicle.controller;

import com.richcomes.garage.auth.security.AccountPrincipal;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/customer")
public class CustomerPortalController {
    private final JdbcTemplate db;
    public CustomerPortalController(JdbcTemplate db) {this.db=db;}

    @GetMapping("/bookings")
    public ResponseEntity<List<Map<String,Object>>> bookings(@AuthenticationPrincipal AccountPrincipal actor) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(db.queryForList("""
            SELECT id,vehicle_id AS "vehicleId",vehicle_number AS "vehicleNumber",requested_date::text AS "requestedDate",
                confirmed_date::text AS "confirmedDate",appointment_time AS "appointmentTime",status,
                service_description AS "serviceDescription",cancellation_reason AS "cancellationReason",
                created_at AS "createdAt"
            FROM garage.appointments WHERE customer_id=? ORDER BY id DESC
            """,actor.customerId()));
    }

    @GetMapping("/service-history")
    public ResponseEntity<List<Map<String,Object>>> history(@AuthenticationPrincipal AccountPrincipal actor) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(db.queryForList("""
            SELECT h.id,h.vehicle_id AS "vehicleId",h.service_date::text AS "serviceDate",h.odometer AS mileage,
                h.summary AS description,j.job_no AS "serviceName",j.status
            FROM garage.service_history h JOIN garage.service_jobs j ON j.id=h.job_id AND j.vehicle_id=h.vehicle_id
            JOIN garage.vehicles v ON v.id=h.vehicle_id AND v.customer_id=j.customer_id
            WHERE j.customer_id=? ORDER BY h.service_date DESC,h.id DESC
            """,actor.customerId()));
    }
}
