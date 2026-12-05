package com.richcomes.garage.vehicle.service;

import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.history.service.ServiceHistoryService;
import com.richcomes.garage.vehicle.dto.CustomerVehicleResponse;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.enums.VehicleStatus;
import com.richcomes.garage.vehicle.repository.VehicleRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerVehicleServiceTest {
    private static final Set<String> CUSTOMER_ROLE = Set.of("CUSTOMER");
    private static final Set<String> SELF_PERMISSION = Set.of("customer:self");

    @Mock VehicleRepository vehicles;
    @Mock ServiceHistoryService serviceHistoryService;
    @InjectMocks CustomerVehicleService service;

    @Test
    void usesPrincipalCustomerIdAndMapsCustomerFields() {
        var vehicle = new Vehicle();
        ReflectionTestUtils.setField(vehicle, "id", 31L);
        vehicle.setVehicleNumber("QA-1001");
        vehicle.setVehicleType("Car");
        vehicle.setBrand("Test Brand");
        vehicle.setModel("Test Model");
        vehicle.setColour("Blue");
        vehicle.setStatus(VehicleStatus.INACTIVE);
        when(vehicles.findByCustomer_Id(7L)).thenReturn(List.of(vehicle));

        var result = service.listVehicles(principal(CUSTOMER_ROLE, SELF_PERMISSION, 7L));

        assertEquals(List.of(new CustomerVehicleResponse(
                31L, "QA-1001", "Car", "Test Brand", "Test Model", "Blue", VehicleStatus.INACTIVE)), result);
        verify(vehicles).findByCustomer_Id(7L);
        verifyNoMoreInteractions(vehicles);
    }

    @Test
    void returnsEmptyListForCustomerWithoutVehicles() {
        when(vehicles.findByCustomer_Id(7L)).thenReturn(List.of());

        assertEquals(List.of(), service.listVehicles(principal(CUSTOMER_ROLE, SELF_PERMISSION, 7L)));
    }

    @Test
    void rejectsMissingOrInvalidCustomerLinkBeforeQuerying() {
        assertForbidden(null);
        assertForbidden(principal(CUSTOMER_ROLE, SELF_PERMISSION, null));
        assertForbidden(principal(CUSTOMER_ROLE, SELF_PERMISSION, 0L));
        verifyNoInteractions(vehicles);
    }

    @Test
    void requiresExactCustomerRoleAndSelfPermissionBeforeQuerying() {
        assertForbidden(principal(CUSTOMER_ROLE, Set.of(), 7L));
        assertForbidden(principal(Set.of("OWNER"), SELF_PERMISSION, 7L));
        assertForbidden(principal(Set.of("CUSTOMER", "CASHIER"), SELF_PERMISSION, 7L));
        verifyNoInteractions(vehicles);
    }

    @Test
    void returnsVehicleDetailsFromAnOwnershipScopedLookup() {
        var vehicle = new Vehicle();
        ReflectionTestUtils.setField(vehicle, "id", 31L);
        vehicle.setVehicleNumber("QA-1001");
        vehicle.setVehicleType("Car");
        vehicle.setBrand("Test Brand");
        vehicle.setModel("Test Model");
        vehicle.setColour("Blue");
        vehicle.setStatus(VehicleStatus.INACTIVE);
        when(vehicles.findByIdAndCustomer_Id(31L, 7L)).thenReturn(Optional.of(vehicle));

        var result = service.getVehicle(31L, principal(CUSTOMER_ROLE, SELF_PERMISSION, 7L));

        assertEquals(new CustomerVehicleResponse(
                31L, "QA-1001", "Car", "Test Brand", "Test Model", "Blue", VehicleStatus.INACTIVE), result);
        verify(vehicles).findByIdAndCustomer_Id(31L, 7L);
        verifyNoMoreInteractions(vehicles);
    }

    @Test
    void returnsNotFoundWhenTheOwnershipScopedLookupHasNoMatch() {
        when(vehicles.findByIdAndCustomer_Id(31L, 7L)).thenReturn(Optional.empty());

        var error = assertThrows(ResponseStatusException.class,
                () -> service.getVehicle(31L, principal(CUSTOMER_ROLE, SELF_PERMISSION, 7L)));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        assertEquals("Vehicle not found", error.getReason());
        verify(vehicles).findByIdAndCustomer_Id(31L, 7L);
        verifyNoMoreInteractions(vehicles);
    }

    @Test
    void rejectsVehicleDetailsWithoutCustomerSelfPermissionBeforeQuerying() {
        var error = assertThrows(ResponseStatusException.class,
                () -> service.getVehicle(31L, principal(CUSTOMER_ROLE, Set.of(), 7L)));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verifyNoInteractions(vehicles);
    }

    @Test
    void ownershipCheckReturnsTheVehicleMatchedToThePrincipal() {
        var vehicle = new Vehicle();
        when(vehicles.findByIdAndCustomer_Id(31L, 7L)).thenReturn(Optional.of(vehicle));

        assertSame(vehicle, service.requireOwnedVehicle(31L, principal(CUSTOMER_ROLE, SELF_PERMISSION, 7L)));
        verify(vehicles).findByIdAndCustomer_Id(31L, 7L);
        verifyNoMoreInteractions(vehicles);
    }

    @Test
    void ownershipCheckReturnsTheSameNotFoundForMissingAndNonOwnedVehicles() {
        when(vehicles.findByIdAndCustomer_Id(31L, 7L)).thenReturn(Optional.of(new Vehicle()));
        when(vehicles.findByIdAndCustomer_Id(31L, 8L)).thenReturn(Optional.empty());
        when(vehicles.findByIdAndCustomer_Id(32L, 8L)).thenReturn(Optional.empty());

        service.requireOwnedVehicle(31L, principal(CUSTOMER_ROLE, SELF_PERMISSION, 7L));
        var otherCustomer = principal(CUSTOMER_ROLE, SELF_PERMISSION, 8L);
        var nonOwned = assertThrows(ResponseStatusException.class,
                () -> service.requireOwnedVehicle(31L, otherCustomer));
        var missing = assertThrows(ResponseStatusException.class,
                () -> service.requireOwnedVehicle(32L, otherCustomer));

        assertEquals(HttpStatus.NOT_FOUND, nonOwned.getStatusCode());
        assertEquals(nonOwned.getStatusCode(), missing.getStatusCode());
        assertEquals(nonOwned.getReason(), missing.getReason());
        verify(vehicles).findByIdAndCustomer_Id(31L, 7L);
        verify(vehicles).findByIdAndCustomer_Id(31L, 8L);
        verify(vehicles).findByIdAndCustomer_Id(32L, 8L);
        verifyNoMoreInteractions(vehicles);
    }

    @Test
    void ownershipCheckDeniesStaffAndMissingCustomerLinksBeforeQuerying() {
        var staff = principal(Set.of("OWNER"), SELF_PERMISSION, 7L);
        var unlinked = principal(CUSTOMER_ROLE, SELF_PERMISSION, null);

        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> service.requireOwnedVehicle(31L, staff)).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> service.requireOwnedVehicle(31L, unlinked)).getStatusCode());
        verifyNoInteractions(vehicles);
    }

    private void assertForbidden(AccountPrincipal principal) {
        var error = assertThrows(ResponseStatusException.class, () -> service.listVehicles(principal));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }

    private AccountPrincipal principal(Set<String> roles, Set<String> permissions, Long customerId) {
        return new AccountPrincipal(42L, null, "synthetic.customer", roles, permissions, customerId);
    }
}
