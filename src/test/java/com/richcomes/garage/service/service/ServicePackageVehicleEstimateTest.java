package com.richcomes.garage.service.service;

import com.richcomes.garage.service.dto.ServicePackageDTO;
import com.richcomes.garage.service.dto.ServiceVehiclePricingDTO;
import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.entity.ServiceItem.PricingType;
import com.richcomes.garage.service.entity.ServicePackage;
import com.richcomes.garage.service.entity.ServicePackageItem;
import com.richcomes.garage.service.repository.ServiceItemRepository;
import com.richcomes.garage.service.repository.ServiceJobRepository;
import com.richcomes.garage.service.repository.ServicePackageItemRepository;
import com.richcomes.garage.service.repository.ServicePackageRepository;
import com.richcomes.garage.service.service.impl.ServicePackageServiceImpl;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.service.VehicleService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ServicePackageVehicleEstimateTest {

    @Mock
    private ServicePackageRepository repository;

    @Mock
    private ServicePackageItemRepository packageItemRepository;

    @Mock
    private ServiceItemRepository serviceItemRepository;

    @Mock
    private ServiceJobRepository jobRepository;

    @Mock
    private ServiceJobItemService jobItemService;

    @Mock
    private VehicleService vehicleService;

    @Mock
    private ServiceVehiclePricingService vehiclePricingService;

    @InjectMocks
    private ServicePackageServiceImpl service;

    private ServicePackage servicePackage;
    private ServiceItem engineWash;
    private ServiceItem bodyWash;
    private ServicePackageItem requiredItem;
    private ServicePackageItem optionalItem;
    private Vehicle vehicle;

    @BeforeEach
    void setUp() {

        vehicle = new Vehicle();
        vehicle.setVehicleType("VAN");

        servicePackage = new ServicePackage();
        servicePackage.setId(5L);
        servicePackage.setPackageCode("PKG-001");
        servicePackage.setName("Full Service");
        servicePackage.setIsActive(true);
        servicePackage.setIsCustomizable(true);

        engineWash = new ServiceItem();
        engineWash.setId(20L);
        engineWash.setName("Engine Wash");
        engineWash.setPricingType(PricingType.FIXED);
        engineWash.setFixedPrice(new BigDecimal("2000.00"));
        engineWash.setIsActive(true);

        bodyWash = new ServiceItem();
        bodyWash.setId(10L);
        bodyWash.setName("Body Wash");
        bodyWash.setPricingType(PricingType.FIXED);
        bodyWash.setFixedPrice(new BigDecimal("1500.00"));
        bodyWash.setIsActive(true);

        requiredItem = new ServicePackageItem();
        requiredItem.setServicePackage(servicePackage);
        requiredItem.setServiceItem(engineWash);
        requiredItem.setIsOptional(false);

        optionalItem = new ServicePackageItem();
        optionalItem.setServicePackage(servicePackage);
        optionalItem.setServiceItem(bodyWash);
        optionalItem.setIsOptional(true);
    }

    private void mockVehicleAndPackage() {

        when(vehicleService.getVehicleEntityById(25L))
                .thenReturn(vehicle);

        when(repository.findById(5L))
                .thenReturn(Optional.of(servicePackage));

        when(packageItemRepository.findByServicePackageId(5L))
                .thenReturn(List.of(requiredItem, optionalItem));
    }

    private void mockFixedPrice(
            ServiceItem item,
            String price) {

        ServiceVehiclePricingDTO pricing =
                new ServiceVehiclePricingDTO();

        pricing.setPricingType(PricingType.FIXED);
        pricing.setFixedPrice(new BigDecimal(price));

        when(serviceItemRepository.findById(item.getId()))
                .thenReturn(Optional.of(item));

        when(vehiclePricingService.resolvePricing(
                item.getId(), vehicle.getVehicleType()))
                .thenReturn(pricing);
    }

    // TEST 01 - Vehicle-specific fixed prices
    @Test
    void estimatePackage_vehicleSpecificPrices() {

        mockVehicleAndPackage();

        mockFixedPrice(engineWash, "2500.00");
        mockFixedPrice(bodyWash, "2000.00");

        ServicePackageDTO result =
                service.estimatePackageForVehicle(
                        5L, 25L, List.of()
                );

        assertEquals(
                new BigDecimal("4500.00"),
                result.getTotalPrice()
        );

        assertEquals(2, result.getItems().size());
    }

    // TEST 02 - Vehicle-specific hourly pricing
    @Test
    void estimatePackage_hourlyPricing() {

        engineWash.setPricingType(PricingType.HOURLY);
        engineWash.setStandardLabourHours(2.0);
        engineWash.setDefaultLabourRate(
                new BigDecimal("2000.00")
        );

        ServiceVehiclePricingDTO pricing =
                new ServiceVehiclePricingDTO();

        pricing.setPricingType(PricingType.HOURLY);
        pricing.setLabourRate(
                new BigDecimal("2500.00")
        );

        mockVehicleAndPackage();

        when(serviceItemRepository.findById(20L))
                .thenReturn(Optional.of(engineWash));

        when(vehiclePricingService.resolvePricing(
                20L, "VAN"))
                .thenReturn(pricing);

        mockFixedPrice(bodyWash, "2000.00");

        ServicePackageDTO result =
                service.estimatePackageForVehicle(
                        5L, 25L, List.of()
                );

        assertEquals(
                new BigDecimal("7000.00"),
                result.getTotalPrice()
        );
    }

    // TEST 03 - Free service
    @Test
    void estimatePackage_freeService() {

        bodyWash.setPricingType(PricingType.FREE);
        bodyWash.setFixedPrice(BigDecimal.ZERO);

        ServiceVehiclePricingDTO pricing =
                new ServiceVehiclePricingDTO();

        pricing.setPricingType(PricingType.FREE);
        pricing.setFixedPrice(BigDecimal.ZERO);

        mockVehicleAndPackage();

        mockFixedPrice(engineWash, "2500.00");

        when(serviceItemRepository.findById(10L))
                .thenReturn(Optional.of(bodyWash));

        when(vehiclePricingService.resolvePricing(
                10L, "VAN"))
                .thenReturn(pricing);

        ServicePackageDTO result =
                service.estimatePackageForVehicle(
                        5L, 25L, List.of()
                );

        assertEquals(
                new BigDecimal("2500.00"),
                result.getTotalPrice()
        );
    }

    // TEST 04 - Exclude optional service
    @Test
    void estimatePackage_customizedPackage() {

        mockVehicleAndPackage();

        mockFixedPrice(engineWash, "2500.00");

        ServicePackageDTO result =
                service.estimatePackageForVehicle(
                        5L, 25L, List.of(10L)
                );

        assertEquals(1, result.getItems().size());

        assertEquals(
                new BigDecimal("2500.00"),
                result.getTotalPrice()
        );

        verify(vehiclePricingService, never())
                .resolvePricing(10L, "VAN");
    }

    // TEST 05 - Use resolved default catalogue prices
    @Test
    void estimatePackage_defaultPrices() {

        vehicle.setVehicleType("CAR");

        mockVehicleAndPackage();

        mockFixedPrice(engineWash, "2000.00");
        mockFixedPrice(bodyWash, "1500.00");

        ServicePackageDTO result =
                service.estimatePackageForVehicle(
                        5L, 25L, List.of()
                );

        assertEquals(
                new BigDecimal("3500.00"),
                result.getTotalPrice()
        );
    }

    // TEST 06 - Reject invalid vehicle ID
    @Test
    void estimatePackage_invalidVehicleId() {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.estimatePackageForVehicle(
                        5L, -1L, List.of()
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                vehicleService,
                repository
        );
    }

    // TEST 07 - Reject missing vehicle type
    @Test
    void estimatePackage_missingVehicleType() {

        vehicle.setVehicleType(null);

        when(vehicleService.getVehicleEntityById(25L))
                .thenReturn(vehicle);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.estimatePackageForVehicle(
                        5L, 25L, List.of()
                )
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verifyNoInteractions(vehiclePricingService);
    }

    // TEST 08 - Estimate must not modify original package
    @Test
    void estimatePackage_doesNotModifyDatabase() {

        mockVehicleAndPackage();

        mockFixedPrice(engineWash, "2500.00");
        mockFixedPrice(bodyWash, "2000.00");

        service.estimatePackageForVehicle(
                5L, 25L, List.of()
        );

        assertEquals(
                new BigDecimal("2000.00"),
                engineWash.getFixedPrice()
        );

        assertEquals(
                new BigDecimal("1500.00"),
                bodyWash.getFixedPrice()
        );

        verify(repository, never())
                .save(any(ServicePackage.class));

        verify(packageItemRepository, never())
                .saveAll(anyList());

        verify(packageItemRepository, never())
                .deleteByServicePackageId(anyLong());

        verifyNoInteractions(jobItemService);
    }
}