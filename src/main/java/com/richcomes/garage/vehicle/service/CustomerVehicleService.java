package com.richcomes.garage.vehicle.service;

import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.history.service.ServiceHistoryService;
import com.richcomes.garage.vehicle.dto.CustomerVehicleResponse;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.repository.VehicleRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;

@Service
public class CustomerVehicleService {
    private final VehicleRepository vehicles;
    private final ServiceHistoryService serviceHistoryService;

    public CustomerVehicleService(
            VehicleRepository vehicles,
            ServiceHistoryService serviceHistoryService) {
        this.vehicles = vehicles;
        this.serviceHistoryService = serviceHistoryService;
    }

    @Transactional(readOnly = true)
    public List<CustomerVehicleResponse> listVehicles(AccountPrincipal principal) {
        return vehicles.findByCustomer_Id(requireCustomerId(principal)).stream()
                .map(this::mapToCustomerResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public CustomerVehicleResponse getVehicle(Long id, AccountPrincipal principal) {
        return mapToCustomerResponse(requireOwnedVehicle(id, principal));
    }

    Vehicle requireOwnedVehicle(Long id, AccountPrincipal principal) {
        return vehicles.findByIdAndCustomer_Id(id, requireCustomerId(principal))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Vehicle not found"));
    }

    private Long requireCustomerId(AccountPrincipal principal) {
        if (principal == null || principal.customerId() == null || principal.customerId() <= 0
                || !principal.roles().equals(Set.of("CUSTOMER"))
                || !principal.permissions().contains("customer:self")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Customer identity required");
        }
        return principal.customerId();
    }

    private CustomerVehicleResponse mapToCustomerResponse(Vehicle vehicle) {
        return new CustomerVehicleResponse(
                vehicle.getId(), vehicle.getVehicleNumber(), vehicle.getVehicleType(),
                vehicle.getBrand(), vehicle.getModel(), vehicle.getColour(), vehicle.getStatus());
    }
}
