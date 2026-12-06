package com.richcomes.garage.service.service;

import com.richcomes.garage.service.dto.ServiceVehiclePricingDTO;
import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.entity.ServiceItem.PricingType;
import com.richcomes.garage.service.entity.ServiceVehiclePricing;
import com.richcomes.garage.service.repository.ServiceItemRepository;
import com.richcomes.garage.service.repository.ServiceVehiclePricingRepository;
import com.richcomes.garage.service.service.impl.ServiceVehiclePricingServiceImpl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ServiceVehiclePricingServiceTest {

    @Mock
    private ServiceVehiclePricingRepository repository;

    @Mock
    private ServiceItemRepository serviceItemRepository;

    @InjectMocks
    private ServiceVehiclePricingServiceImpl service;

    private ServiceItem serviceItem;
    private ServiceVehiclePricing pricing;
    private ServiceVehiclePricingDTO dto;

    @BeforeEach
    void setUp() {

        serviceItem = new ServiceItem();

        serviceItem.setId(1L);
        serviceItem.setServiceCode("BW-001");
        serviceItem.setName("Body Wash");
        serviceItem.setPricingType(PricingType.FIXED);
        serviceItem.setFixedPrice(new BigDecimal("1500.00"));
        serviceItem.setIsActive(true);

        pricing = new ServiceVehiclePricing();

        pricing.setId(10L);
        pricing.setServiceItem(serviceItem);
        pricing.setVehicleType("VAN");
        pricing.setFixedPrice(new BigDecimal("2000.00"));
        pricing.setIsActive(true);

        dto = new ServiceVehiclePricingDTO();

        dto.setServiceItemId(1L);
        dto.setVehicleType("van");
        dto.setFixedPrice(new BigDecimal("2000.00"));
        dto.setIsActive(true);
    }

    private void mockServiceItem() {

        when(serviceItemRepository.findById(1L))
                .thenReturn(Optional.of(serviceItem));
    }

    private void mockSave() {

        when(repository.save(any(ServiceVehiclePricing.class)))
                .thenAnswer(invocation ->
                        invocation.getArgument(0));
    }

    // TEST 01 - Create fixed vehicle pricing
    @Test
    void createPricing_fixedPrice_success() {

        mockServiceItem();
        mockSave();

        ServiceVehiclePricingDTO result =
                service.createPricing(dto);

        assertEquals("VAN", result.getVehicleType());
        assertEquals(PricingType.FIXED, result.getPricingType());

        assertEquals(
                new BigDecimal("2000.00"),
                result.getFixedPrice()
        );

        assertNull(result.getLabourRate());
        assertTrue(result.getIsActive());

        verify(repository)
                .save(any(ServiceVehiclePricing.class));
    }

    // TEST 02 - Create hourly vehicle pricing
    @Test
    void createPricing_hourlyRate_success() {

        serviceItem.setPricingType(PricingType.HOURLY);
        serviceItem.setFixedPrice(null);

        dto.setFixedPrice(null);
        dto.setLabourRate(new BigDecimal("2500.00"));

        mockServiceItem();
        mockSave();

        ServiceVehiclePricingDTO result =
                service.createPricing(dto);

        assertEquals(PricingType.HOURLY,
                result.getPricingType());

        assertEquals(
                new BigDecimal("2500.00"),
                result.getLabourRate()
        );

        assertNull(result.getFixedPrice());
    }

    // TEST 03 - Reject duplicate pricing
    @Test
    void createPricing_duplicateVehicleType() {

        mockServiceItem();

        when(repository.existsByServiceItemIdAndVehicleType(
                1L, "VAN"))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createPricing(dto)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceVehiclePricing.class));
    }

    // TEST 04 - Reject negative fixed price
    @Test
    void createPricing_negativePrice() {

        dto.setFixedPrice(new BigDecimal("-500"));

        mockServiceItem();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createPricing(dto)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceVehiclePricing.class));
    }

    // TEST 05 - Reject invalid vehicle type
    @Test
    void createPricing_invalidVehicleType() {

        dto.setVehicleType("VAN@123");

        mockServiceItem();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createPricing(dto)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );
    }

    // TEST 06 - Free services cannot have custom prices
    @Test
    void createPricing_freeService() {

        serviceItem.setPricingType(PricingType.FREE);

        mockServiceItem();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createPricing(dto)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceVehiclePricing.class));
    }

    // TEST 07 - Resolve vehicle-specific fixed price
    @Test
    void resolvePricing_customFixedPrice() {

        mockServiceItem();

        when(repository
                .findByServiceItemIdAndVehicleTypeAndIsActiveTrue(
                        1L, "VAN"))
                .thenReturn(Optional.of(pricing));

        ServiceVehiclePricingDTO result =
                service.resolvePricing(1L, "van");

        assertEquals("VAN", result.getVehicleType());

        assertEquals(
                new BigDecimal("2000.00"),
                result.getFixedPrice()
        );
    }

    // TEST 08 - Resolve vehicle-specific hourly price
    @Test
    void resolvePricing_customHourlyRate() {

        serviceItem.setPricingType(PricingType.HOURLY);

        pricing.setFixedPrice(null);
        pricing.setLabourRate(new BigDecimal("2500.00"));

        mockServiceItem();

        when(repository
                .findByServiceItemIdAndVehicleTypeAndIsActiveTrue(
                        1L, "VAN"))
                .thenReturn(Optional.of(pricing));

        ServiceVehiclePricingDTO result =
                service.resolvePricing(1L, "VAN");

        assertEquals(PricingType.HOURLY,
                result.getPricingType());

        assertEquals(
                new BigDecimal("2500.00"),
                result.getLabourRate()
        );
    }

    // TEST 09 - Default fixed price fallback
    @Test
    void resolvePricing_defaultFixedPrice() {

        mockServiceItem();

        when(repository
                .findByServiceItemIdAndVehicleTypeAndIsActiveTrue(
                        1L, "CAR"))
                .thenReturn(Optional.empty());

        ServiceVehiclePricingDTO result =
                service.resolvePricing(1L, "CAR");

        assertEquals(
                new BigDecimal("1500.00"),
                result.getFixedPrice()
        );

        assertNull(result.getId());
    }

    // TEST 10 - Default hourly rate fallback
    @Test
    void resolvePricing_defaultHourlyRate() {

        serviceItem.setPricingType(PricingType.HOURLY);

        serviceItem.setDefaultLabourRate(
                new BigDecimal("1800.00")
        );

        mockServiceItem();

        when(repository
                .findByServiceItemIdAndVehicleTypeAndIsActiveTrue(
                        1L, "CAR"))
                .thenReturn(Optional.empty());

        ServiceVehiclePricingDTO result =
                service.resolvePricing(1L, "CAR");

        assertEquals(
                new BigDecimal("1800.00"),
                result.getLabourRate()
        );

        assertNull(result.getFixedPrice());
    }

    // TEST 11 - Free service remains free
    @Test
    void resolvePricing_freeService() {

        serviceItem.setPricingType(PricingType.FREE);

        mockServiceItem();

        ServiceVehiclePricingDTO result =
                service.resolvePricing(1L, "SUV");

        assertEquals(PricingType.FREE,
                result.getPricingType());

        assertEquals(
                BigDecimal.ZERO,
                result.getFixedPrice()
        );

        assertEquals(
                BigDecimal.ZERO,
                result.getLabourRate()
        );

        verifyNoInteractions(repository);
    }

    // TEST 12 - Update vehicle-specific price
    @Test
    void updatePricing_success() {

        ServiceVehiclePricingDTO updatedDTO =
                new ServiceVehiclePricingDTO();

        updatedDTO.setFixedPrice(
                new BigDecimal("2200.00")
        );

        when(repository.findById(10L))
                .thenReturn(Optional.of(pricing));

        mockSave();

        ServiceVehiclePricingDTO result =
                service.updatePricing(10L, updatedDTO);

        assertEquals(
                new BigDecimal("2200.00"),
                result.getFixedPrice()
        );

        assertEquals("VAN", result.getVehicleType());
    }

    // TEST 13 - Deactivate vehicle pricing
    @Test
    void deactivatePricing_success() {

        when(repository.findById(10L))
                .thenReturn(Optional.of(pricing));

        service.deactivatePricing(10L);

        assertFalse(pricing.getIsActive());

        verify(repository).save(pricing);
    }

    // TEST 14 - Reject incompatible pricing configuration
    @Test
    void resolvePricing_incompatiblePricing() {

        pricing.setLabourRate(
                new BigDecimal("2500.00")
        );

        mockServiceItem();

        when(repository
                .findByServiceItemIdAndVehicleTypeAndIsActiveTrue(
                        1L, "VAN"))
                .thenReturn(Optional.of(pricing));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.resolvePricing(1L, "VAN")
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );
    }

    // TEST 15 - Reject inactive service
    @Test
    void resolvePricing_inactiveService() {

        serviceItem.setIsActive(false);

        mockServiceItem();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.resolvePricing(1L, "VAN")
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verifyNoInteractions(repository);
    }
}