package com.richcomes.garage.service.controller;

import com.richcomes.garage.service.dto.ServiceQuotationDTO;
import com.richcomes.garage.service.entity.ServiceQuotation.QuotationStatus;
import com.richcomes.garage.service.service.ServiceQuotationService;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/service-quotations")
public class ServiceQuotationController {

    private final ServiceQuotationService service;

    public ServiceQuotationController(
            ServiceQuotationService service) {

        this.service = service;
    }

    // CREATE QUOTATION

    @PostMapping
    public ResponseEntity<ServiceQuotationDTO> createQuotation(
            @RequestBody ServiceQuotationDTO quotationDTO) {

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(service.createQuotation(quotationDTO));
    }

    // GET QUOTATION BY ID

    @GetMapping("/{id}")
    public ResponseEntity<ServiceQuotationDTO> getQuotationById(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                service.getQuotationById(id)
        );
    }

    // GET QUOTATION BY NUMBER

    @GetMapping("/no/{quotationNo}")
    public ResponseEntity<ServiceQuotationDTO> getQuotationByNo(
            @PathVariable String quotationNo) {

        return ResponseEntity.ok(
                service.getQuotationByNo(quotationNo)
        );
    }

    // UPDATE DRAFT QUOTATION

    @PutMapping("/{id}")
    public ResponseEntity<ServiceQuotationDTO> updateQuotation(
            @PathVariable Long id,
            @RequestBody ServiceQuotationDTO quotationDTO) {

        return ResponseEntity.ok(
                service.updateQuotation(
                        id,
                        quotationDTO
                )
        );
    }

    // ISSUE QUOTATION

    @PatchMapping("/{id}/issue")
    public ResponseEntity<ServiceQuotationDTO> issueQuotation(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                service.issueQuotation(id)
        );
    }

    // CANCEL QUOTATION

    @PatchMapping("/{id}/cancel")
    public ResponseEntity<ServiceQuotationDTO> cancelQuotation(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                service.cancelQuotation(id)
        );
    }

    // SEARCH QUOTATIONS

    @GetMapping("/search")
    public ResponseEntity<Page<ServiceQuotationDTO>> searchQuotations(

            @RequestParam(required = false)
            String quotationNo,

            @RequestParam(required = false)
            Long customerId,

            @RequestParam(required = false)
            Long vehicleId,

            @RequestParam(required = false)
            QuotationStatus status,

            @RequestParam(required = false)
            @DateTimeFormat(
                    iso = DateTimeFormat.ISO.DATE
            )
            LocalDate fromDate,

            @RequestParam(required = false)
            @DateTimeFormat(
                    iso = DateTimeFormat.ISO.DATE
            )
            LocalDate toDate,

            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(defaultValue = "20")
            int size) {

        if (page < 0 || size < 1 || size > 100) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid page or page size"
            );
        }

        Pageable pageable = PageRequest.of(
                page,
                size,
                Sort.by(
                        Sort.Direction.DESC,
                        "createdAt",
                        "id"
                )
        );

        return ResponseEntity.ok(
                service.searchQuotations(
                        quotationNo,
                        customerId,
                        vehicleId,
                        status,
                        fromDate,
                        toDate,
                        pageable
                )
        );
    }
}