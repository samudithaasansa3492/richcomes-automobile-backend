package com.richcomes.garage.service.service;

import com.richcomes.garage.service.dto.ServiceJobItemDTO;
import com.richcomes.garage.service.dto.ServiceVehiclePricingDTO;
import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.entity.ServiceItem.PricingType;
import com.richcomes.garage.service.entity.ServiceJob;
import com.richcomes.garage.service.entity.ServiceJobItem;
import com.richcomes.garage.service.repository.ServiceItemRepository;
import com.richcomes.garage.service.repository.ServiceJobItemRepository;
import com.richcomes.garage.service.repository.ServiceJobRepository;
import com.richcomes.garage.service.service.impl.ServiceJobItemServiceImpl;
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
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ServiceJobItemServiceTest {

    @Mock
    private ServiceJobItemRepository repository;

    @Mock
    private ServiceJobRepository jobRepository;

    @Mock
    private ServiceItemRepository itemRepository;

    @Mock
    private VehicleService vehicleService;

    @Mock
    private ServiceVehiclePricingService vehiclePricingService;

    @InjectMocks
    private ServiceJobItemServiceImpl service;

    private ServiceJob job;
    private ServiceItem item;
    private ServiceJobItemDTO dto;
    private Vehicle vehicle;
    private ServiceVehiclePricingDTO pricing;

    @BeforeEach
    void setUp() {

        job = new ServiceJob();

        job.setId(1L);
        job.setVehicleId(25L);
        job.setStatus(ServiceJob.JobStatus.IN_PROGRESS);

        item = new ServiceItem();

        item.setId(2L);
        item.setName("Body Wash");
        item.setIsActive(true);

        vehicle = new Vehicle();
        vehicle.setVehicleType("CAR");

        pricing = new ServiceVehiclePricingDTO();
        pricing.setServiceItemId(2L);
        pricing.setVehicleType("CAR");
        pricing.setIsActive(true);

        dto = new ServiceJobItemDTO();

        dto.setServiceJobId(1L);
        dto.setServiceItemId(2L);
    }

    private void mockJobAndItem() {

        when(jobRepository.findLockedById(1L))
                .thenReturn(Optional.of(job));

        when(itemRepository.findById(2L))
                .thenReturn(Optional.of(item));
    }

    private void mockVehiclePricing() {

        when(vehicleService.getVehicleEntityById(25L))
                .thenReturn(vehicle);

        when(vehiclePricingService.resolvePricing(
                2L, vehicle.getVehicleType()))
                .thenReturn(pricing);
    }

    private void mockSave() {

        when(repository.save(any(ServiceJobItem.class)))
                .thenAnswer(invocation ->
                        invocation.getArgument(0));
    }

    // =====================================================
    // FLEXIBLE PRICING TESTS
    // =====================================================

    // TEST 01 - Fixed pricing
    @Test
    void addJobItem_fixedPricing() {

        item.setPricingType(PricingType.FIXED);
        item.setFixedPrice(new BigDecimal("1500.00"));

        pricing.setPricingType(PricingType.FIXED);
        pricing.setFixedPrice(new BigDecimal("1500.00"));

        mockJobAndItem();
        mockVehiclePricing();
        mockSave();

        ServiceJobItemDTO result =
                service.addJobItem(dto);

        assertEquals(1.0, result.getLabourHours());

        assertEquals(
                new BigDecimal("1500.00"),
                result.getLabourRate()
        );

        assertEquals(
                new BigDecimal("1500.00"),
                result.getTotalAmount()
        );
    }

    // TEST 02 - Hourly pricing
    @Test
    void addJobItem_hourlyPricing() {

        item.setPricingType(PricingType.HOURLY);

        item.setDefaultLabourRate(
                new BigDecimal("2000.00")
        );

        pricing.setPricingType(PricingType.HOURLY);

        pricing.setLabourRate(
                new BigDecimal("2000.00")
        );

        dto.setLabourHours(2.5);

        mockJobAndItem();
        mockVehiclePricing();
        mockSave();

        ServiceJobItemDTO result =
                service.addJobItem(dto);

        assertEquals(2.5, result.getLabourHours());

        assertEquals(
                new BigDecimal("2000.00"),
                result.getLabourRate()
        );

        assertEquals(
                new BigDecimal("5000.00"),
                result.getTotalAmount()
        );
    }

    // TEST 03 - Free pricing
    @Test
    void addJobItem_freePricing() {

        item.setPricingType(PricingType.FREE);

        pricing.setPricingType(PricingType.FREE);
        pricing.setFixedPrice(BigDecimal.ZERO);
        pricing.setLabourRate(BigDecimal.ZERO);

        mockJobAndItem();
        mockVehiclePricing();
        mockSave();

        ServiceJobItemDTO result =
                service.addJobItem(dto);

        assertEquals(
                BigDecimal.ZERO,
                result.getLabourRate()
        );

        assertEquals(
                BigDecimal.ZERO,
                result.getTotalAmount()
        );
    }

    // TEST 04 - Default labour hours
    @Test
    void addJobItem_defaultLabourHours() {

        item.setPricingType(PricingType.HOURLY);
        item.setStandardLabourHours(2.0);

        item.setDefaultLabourRate(
                new BigDecimal("1500.00")
        );

        pricing.setPricingType(PricingType.HOURLY);

        pricing.setLabourRate(
                new BigDecimal("1500.00")
        );

        mockJobAndItem();
        mockVehiclePricing();
        mockSave();

        ServiceJobItemDTO result =
                service.addJobItem(dto);

        assertEquals(2.0, result.getLabourHours());

        assertEquals(
                new BigDecimal("3000.00"),
                result.getTotalAmount()
        );
    }

    // TEST 05 - Invalid labour hours
    @Test
    void addJobItem_invalidHours() {

        item.setPricingType(PricingType.HOURLY);

        pricing.setPricingType(PricingType.HOURLY);

        pricing.setLabourRate(
                new BigDecimal("2000.00")
        );

        dto.setLabourHours(-2.0);

        mockJobAndItem();
        mockVehiclePricing();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addJobItem(dto)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceJobItem.class));
    }

    // TEST 06 - Inactive service
    @Test
    void addJobItem_inactiveService() {

        item.setIsActive(false);

        mockJobAndItem();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addJobItem(dto)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceJobItem.class));

        verifyNoInteractions(vehiclePricingService);
    }

    // TEST 07 - Reject completed job modification
    @Test
    void addJobItem_completedJob() {

        job.setStatus(
                ServiceJob.JobStatus.COMPLETED
        );

        when(jobRepository.findLockedById(1L))
                .thenReturn(Optional.of(job));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addJobItem(dto)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceJobItem.class));

        verifyNoInteractions(vehiclePricingService);
    }

    // TEST 08 - Use default resolved catalogue price
    @Test
    void addJobItem_usesCataloguePrice() {

        item.setPricingType(PricingType.FIXED);

        item.setFixedPrice(
                new BigDecimal("1500.00")
        );

        pricing.setPricingType(PricingType.FIXED);

        pricing.setFixedPrice(
                new BigDecimal("1500.00")
        );

        mockJobAndItem();
        mockVehiclePricing();
        mockSave();

        ServiceJobItemDTO result =
                service.addJobItem(dto);

        assertEquals(
                new BigDecimal("1500.00"),
                result.getTotalAmount()
        );

        assertEquals(
                new BigDecimal("1500.00"),
                result.getLabourRate()
        );

        verify(vehiclePricingService)
                .resolvePricing(2L, "CAR");
    }

    // TEST 09 - Remove job item
    @Test
    void removeJobItem_success() {

        ServiceJobItem jobItem =
                new ServiceJobItem();

        jobItem.setId(10L);
        jobItem.setServiceJob(job);

        when(repository.findById(10L))
                .thenReturn(Optional.of(jobItem));

        when(jobRepository.findLockedById(1L))
                .thenReturn(Optional.of(job));

        service.removeJobItem(10L);

        verify(repository).delete(jobItem);
    }

    // TEST 10 - Reject removal from completed job
    @Test
    void removeJobItem_completedJob() {

        job.setStatus(
                ServiceJob.JobStatus.COMPLETED
        );

        ServiceJobItem jobItem =
                new ServiceJobItem();

        jobItem.setId(10L);
        jobItem.setServiceJob(job);

        when(repository.findById(10L))
                .thenReturn(Optional.of(jobItem));

        when(jobRepository.findLockedById(1L))
                .thenReturn(Optional.of(job));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.removeJobItem(10L)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(repository, never())
                .delete(any(ServiceJobItem.class));
    }

    // =====================================================
    // VEHICLE TYPE PRICING INTEGRATION TESTS
    // =====================================================

    // TEST 11 - Vehicle-specific fixed price
    @Test
    void addJobItem_vehicleSpecificFixedPrice() {

        vehicle.setVehicleType("VAN");

        item.setPricingType(PricingType.FIXED);

        item.setFixedPrice(
                new BigDecimal("1500.00")
        );

        pricing.setVehicleType("VAN");
        pricing.setPricingType(PricingType.FIXED);

        pricing.setFixedPrice(
                new BigDecimal("2000.00")
        );

        mockJobAndItem();
        mockVehiclePricing();
        mockSave();

        ServiceJobItemDTO result =
                service.addJobItem(dto);

        assertEquals(
                new BigDecimal("2000.00"),
                result.getTotalAmount()
        );

        assertEquals(
                new BigDecimal("2000.00"),
                result.getLabourRate()
        );

        verify(vehicleService)
                .getVehicleEntityById(25L);

        verify(vehiclePricingService)
                .resolvePricing(2L, "VAN");
    }

    // TEST 12 - Vehicle-specific hourly rate
    @Test
    void addJobItem_vehicleSpecificHourlyRate() {

        vehicle.setVehicleType("SUV");

        item.setPricingType(PricingType.HOURLY);

        item.setDefaultLabourRate(
                new BigDecimal("2000.00")
        );

        dto.setLabourHours(2.0);

        pricing.setVehicleType("SUV");
        pricing.setPricingType(PricingType.HOURLY);

        pricing.setLabourRate(
                new BigDecimal("2500.00")
        );

        mockJobAndItem();
        mockVehiclePricing();
        mockSave();

        ServiceJobItemDTO result =
                service.addJobItem(dto);

        assertEquals(
                new BigDecimal("2500.00"),
                result.getLabourRate()
        );

        assertEquals(
                new BigDecimal("5000.00"),
                result.getTotalAmount()
        );

        verify(vehiclePricingService)
                .resolvePricing(2L, "SUV");
    }

    // TEST 13 - Reject missing vehicle
    @Test
    void addJobItem_missingVehicleId() {

        job.setVehicleId(null);

        mockJobAndItem();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addJobItem(dto)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                vehicleService,
                vehiclePricingService
        );

        verify(repository, never())
                .save(any(ServiceJobItem.class));
    }

    // TEST 14 - Reject missing vehicle type
    @Test
    void addJobItem_missingVehicleType() {

        vehicle.setVehicleType(null);

        mockJobAndItem();

        when(vehicleService.getVehicleEntityById(25L))
                .thenReturn(vehicle);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addJobItem(dto)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verifyNoInteractions(vehiclePricingService);

        verify(repository, never())
                .save(any(ServiceJobItem.class));
    }

    // TEST 15 - Reject incompatible pricing type
    @Test
    void addJobItem_incompatiblePricingType() {

        item.setPricingType(PricingType.FIXED);

        pricing.setPricingType(PricingType.HOURLY);

        pricing.setLabourRate(
                new BigDecimal("2000.00")
        );

        mockJobAndItem();
        mockVehiclePricing();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addJobItem(dto)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceJobItem.class));
    }
}