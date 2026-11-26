package com.richcomes.garage.history.service;

import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.repository.VehicleRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VehicleCustomerResolverImplTest {

    @Mock
    private VehicleRepository vehicleRepository;

    @Mock
    private Vehicle vehicle;

    @Mock
    private Customer customer;

    @InjectMocks
    private VehicleCustomerResolverImpl resolver;

    private static final Long VEHICLE_ID = 10L;

    private static final Long CUSTOMER_ID = 1L;

    @BeforeEach
    void setUp() {

        // Individual tests configure only the mocks
        // required for their specific scenarios.
    }

    // =====================================================
    // SUCCESSFUL CUSTOMER RESOLUTION
    // =====================================================

    @Test
    void resolveCustomerId_withValidVehicle_returnsCustomerId() {

        when(vehicleRepository.findById(VEHICLE_ID))
                .thenReturn(Optional.of(vehicle));

        when(vehicle.getCustomer())
                .thenReturn(customer);

        when(customer.getId())
                .thenReturn(CUSTOMER_ID);

        Long result =
                resolver.resolveCustomerId(VEHICLE_ID);

        assertNotNull(result);

        assertEquals(
                CUSTOMER_ID,
                result
        );

        verify(vehicleRepository)
                .findById(VEHICLE_ID);
    }

    // =====================================================
    // VEHICLE ID VALIDATION
    // =====================================================

    @Test
    void resolveCustomerId_withNullVehicleId_throwsException() {

        assertThrows(
                IllegalArgumentException.class,
                () -> resolver.resolveCustomerId(null)
        );

        verifyNoInteractions(vehicleRepository);
    }

    @Test
    void resolveCustomerId_withZeroVehicleId_throwsException() {

        assertThrows(
                IllegalArgumentException.class,
                () -> resolver.resolveCustomerId(0L)
        );

        verifyNoInteractions(vehicleRepository);
    }

    @Test
    void resolveCustomerId_withNegativeVehicleId_throwsException() {

        assertThrows(
                IllegalArgumentException.class,
                () -> resolver.resolveCustomerId(-1L)
        );

        verifyNoInteractions(vehicleRepository);
    }

    // =====================================================
    // VEHICLE NOT FOUND
    // =====================================================

    @Test
    void resolveCustomerId_withVehicleNotFound_returnsNull() {

        when(vehicleRepository.findById(999L))
                .thenReturn(Optional.empty());

        Long result =
                resolver.resolveCustomerId(999L);

        assertNull(result);

        verify(vehicleRepository)
                .findById(999L);

        verifyNoInteractions(customer);
    }

    // =====================================================
    // VEHICLE WITHOUT CUSTOMER
    // =====================================================

    @Test
    void resolveCustomerId_withVehicleNoCustomer_returnsNull() {

        when(vehicleRepository.findById(VEHICLE_ID))
                .thenReturn(Optional.of(vehicle));

        when(vehicle.getCustomer())
                .thenReturn(null);

        Long result =
                resolver.resolveCustomerId(VEHICLE_ID);

        assertNull(result);

        verify(vehicleRepository)
                .findById(VEHICLE_ID);

        verifyNoInteractions(customer);
    }

    // =====================================================
    // CUSTOMER WITHOUT ID
    // =====================================================

    @Test
    void resolveCustomerId_withCustomerWithoutId_returnsNull() {

        when(vehicleRepository.findById(VEHICLE_ID))
                .thenReturn(Optional.of(vehicle));

        when(vehicle.getCustomer())
                .thenReturn(customer);

        when(customer.getId())
                .thenReturn(null);

        Long result =
                resolver.resolveCustomerId(VEHICLE_ID);

        assertNull(result);
    }

    // =====================================================
    // REPOSITORY FAILURE
    // =====================================================

    @Test
    void resolveCustomerId_withRepositoryException_propagatesException() {

        RuntimeException expected =
                new RuntimeException("DB error");

        when(vehicleRepository.findById(VEHICLE_ID))
                .thenThrow(expected);

        RuntimeException actual = assertThrows(
                RuntimeException.class,
                () -> resolver.resolveCustomerId(VEHICLE_ID)
        );

        assertSame(expected, actual);

        verify(vehicleRepository)
                .findById(VEHICLE_ID);
    }

    // =====================================================
    // MULTIPLE RESOLUTION REQUESTS
    // =====================================================

    @Test
    void resolveCustomerId_multipleVehicles_returnsCorrectCustomers() {

        Vehicle secondVehicle = mock(Vehicle.class);

        Customer secondCustomer = mock(Customer.class);

        when(vehicleRepository.findById(10L))
                .thenReturn(Optional.of(vehicle));

        when(vehicleRepository.findById(20L))
                .thenReturn(Optional.of(secondVehicle));

        when(vehicle.getCustomer())
                .thenReturn(customer);

        when(secondVehicle.getCustomer())
                .thenReturn(secondCustomer);

        when(customer.getId())
                .thenReturn(1L);

        when(secondCustomer.getId())
                .thenReturn(2L);

        assertEquals(
                1L,
                resolver.resolveCustomerId(10L)
        );

        assertEquals(
                2L,
                resolver.resolveCustomerId(20L)
        );

        verify(vehicleRepository).findById(10L);

        verify(vehicleRepository).findById(20L);
    }

    @Test
    void resolveCustomerId_repeatedRequests_returnsSameCustomer() {

        when(vehicleRepository.findById(VEHICLE_ID))
                .thenReturn(Optional.of(vehicle));

        when(vehicle.getCustomer())
                .thenReturn(customer);

        when(customer.getId())
                .thenReturn(CUSTOMER_ID);

        Long first =
                resolver.resolveCustomerId(VEHICLE_ID);

        Long second =
                resolver.resolveCustomerId(VEHICLE_ID);

        assertEquals(CUSTOMER_ID, first);

        assertEquals(first, second);

        verify(vehicleRepository, times(2))
                .findById(VEHICLE_ID);
    }
}
