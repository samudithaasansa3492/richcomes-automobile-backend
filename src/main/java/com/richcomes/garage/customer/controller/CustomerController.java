package com.richcomes.garage.customer.controller;

import com.richcomes.garage.customer.dto.CustomerCreateRequest;
import com.richcomes.garage.customer.dto.CustomerResponse;
import com.richcomes.garage.customer.dto.CustomerUpdateRequest;
import com.richcomes.garage.customer.service.CustomerService;
import com.richcomes.garage.auth.security.AccountPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/customers")
public class CustomerController {

    private final CustomerService customerService;

    public CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @PostMapping
    public ResponseEntity<CustomerResponse> createCustomer(
            @Valid @RequestBody CustomerCreateRequest request) {

        CustomerResponse response =
                customerService.createCustomer(request);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @GetMapping
    public ResponseEntity<List<CustomerResponse>> getAllCustomers() {

        return ResponseEntity.ok(
                customerService.getAllCustomers()
        );
    }

    @GetMapping("/{id}")
    public ResponseEntity<CustomerResponse> getCustomerById(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                customerService.getCustomerById(id)
        );
    }

    @GetMapping("/nic/{nic}")
    public ResponseEntity<CustomerResponse> getCustomerByNic(
            @PathVariable String nic) {

        return ResponseEntity.ok(
                customerService.getCustomerByNic(nic)
        );
    }

    @GetMapping("/search")
    public ResponseEntity<List<CustomerResponse>> searchByName(
            @RequestParam String name) {

        return ResponseEntity.ok(
                customerService.searchCustomersByName(name)
        );
    }

    @GetMapping(value = "/search", params = {"query", "!name"})
    public ResponseEntity<List<CustomerResponse>> searchCustomers(
            @RequestParam String query) {

        return ResponseEntity.ok(customerService.searchCustomers(query));
    }

    @GetMapping("/search/page")
    public ResponseEntity<Page<CustomerResponse>> searchCustomerPage(
            @RequestParam(required = false) String query,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {

        return ResponseEntity.ok(
                customerService.searchCustomers(query, status, page, size)
        );
    }

    @PutMapping("/{id}")
    public ResponseEntity<CustomerResponse> updateCustomer(
            @PathVariable Long id,
            @Valid @RequestBody CustomerUpdateRequest request,
            @AuthenticationPrincipal AccountPrincipal actor) {

        return ResponseEntity.ok(
                customerService.updateCustomer(id, request, actor)
        );
    }

    @PatchMapping("/{id}/suspend")
    public ResponseEntity<CustomerResponse> suspendCustomer(
            @PathVariable Long id,
            @AuthenticationPrincipal AccountPrincipal actor) {

        return ResponseEntity.ok(
                customerService.suspendCustomer(id, actor)
        );
    }

    @PatchMapping("/{id}/activate")
    public ResponseEntity<CustomerResponse> activateCustomer(
            @PathVariable Long id,
            @AuthenticationPrincipal AccountPrincipal actor) {

        return ResponseEntity.ok(
                customerService.activateCustomer(id, actor)
        );
    }
}
