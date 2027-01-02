package com.richcomes.garage.vehicle.dto;

import com.richcomes.garage.customer.dto.CustomerCreateRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public class VehicleWithCustomerCreateRequest extends VehicleRegistrationDetails {
    @Valid
    @NotNull(message = "Customer details are required")
    private CustomerCreateRequest customer;

    public CustomerCreateRequest getCustomer() {
        return customer;
    }

    public void setCustomer(CustomerCreateRequest customer) {
        this.customer = customer;
    }
}
