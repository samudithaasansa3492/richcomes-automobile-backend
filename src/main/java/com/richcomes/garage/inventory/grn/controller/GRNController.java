
package com.richcomes.garage.inventory.grn.controller;

import com.richcomes.garage.inventory.grn.dto.request.GRNRequest;
import com.richcomes.garage.inventory.grn.dto.response.GRNResponse;
import com.richcomes.garage.inventory.grn.service.GRNService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/inventory/grns")
public class GRNController {

    private final GRNService grnService;

    public GRNController(GRNService grnService) {
        this.grnService = grnService;
    }

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.JdbcTemplate db;

    public record ItemCost(long stockItemId, java.math.BigDecimal lastCost,
                           java.math.BigDecimal averageCost) {}

    // PurchasingGate protects this controller. This is a historical purchase
    // average per base unit, not a change to the stored stock valuation.
    @GetMapping("/item-costs")
    public ResponseEntity<List<ItemCost>> itemCosts() {
        var costs = db.query("""
            SELECT i.id, NULLIF(i.unit_cost,0),
                   ROUND(SUM(ROUND(COALESCE(l.input_cost,l.unit_cost) *
                        COALESCE(l.pack_count::numeric,l.received_quantity),2))
                        / NULLIF(SUM(l.received_quantity),0),2)
              FROM garage.stock_items i
              LEFT JOIN (garage.grn_items l INNER JOIN garage.grns g
                         ON g.id=l.grn_id AND g.status='CONFIRMED')
                ON l.stock_item_id=i.id AND (l.receipt_unit IS NULL OR l.receipt_unit=i.unit)
             GROUP BY i.id,i.unit_cost
             ORDER BY i.id
            """, (row, index) -> new ItemCost(row.getLong(1),
                    row.getBigDecimal(2),row.getBigDecimal(3)));
        return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore()).body(costs);
    }

    // CREATE DRAFT GRN
    @PostMapping
    public ResponseEntity<GRNResponse> createDraft(
            @Valid @RequestBody GRNRequest request) {

        GRNResponse response = grnService.createDraft(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    // GET ALL GRNS
    @GetMapping
    public ResponseEntity<List<GRNResponse>> getAllGRNs() {

        return ResponseEntity.ok(grnService.getAllGRNs());
    }

    // GET GRN BY ID
    @GetMapping("/{id}")
    public ResponseEntity<GRNResponse> getGRNById(
            @PathVariable Long id) {

        return ResponseEntity.ok(grnService.getGRNById(id));
    }

    // CONFIRM DRAFT GRN
    // Stock increases only when GRNService confirms.
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/{id}/confirm")
    public ResponseEntity<GRNResponse> confirmGRN(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                grnService.confirmGRN(id)
        );
    }

    // CANCEL DRAFT GRN
    // Only DRAFT GRNs can be cancelled.
    // Confirmed GRNs cannot be cancelled using this endpoint.
    @PreAuthorize("isAuthenticated()")
    @PostMapping(value="/{id}/cancel", params="!reverse")
    public ResponseEntity<GRNResponse> cancelGRN(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                grnService.cancelGRN(id)
        );
    }

    public record Reversal(String reason) {}

    @PostMapping(value="/{id}/cancel", params="reverse=true")
    @PreAuthorize("hasAuthority('inventory:grn:cancel')")
    public ResponseEntity<GRNResponse> reverse(@PathVariable Long id, @RequestBody Reversal body) {
        return ResponseEntity.ok(grnService.reverseReceipt(id, body.reason()));
    }
}
