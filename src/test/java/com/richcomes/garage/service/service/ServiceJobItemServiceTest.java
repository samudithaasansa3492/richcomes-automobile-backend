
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
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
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

    // =====================================================
    // TEST SETUP
    // =====================================================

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

    // =====================================================
    // MOCK HELPERS
    // =====================================================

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
                2L,
                vehicle.getVehicleType()
        )).thenReturn(pricing);
    }

    private void mockSave() {

        when(repository.save(any(ServiceJobItem.class)))
                .thenAnswer(invocation ->
                        invocation.getArgument(0));
    }

    private void configureFixedSnapshotPricing() {

        item.setPricingType(PricingType.FIXED);

        pricing.setPricingType(PricingType.FIXED);

        pricing.setFixedPrice(
                new BigDecimal("1500.00")
        );
    }

    private void configureHourlySnapshotPricing(
            String rate) {

        item.setPricingType(PricingType.HOURLY);

        pricing.setPricingType(PricingType.HOURLY);

        pricing.setLabourRate(
                new BigDecimal(rate)
        );
    }

    // =====================================================
    // FLEXIBLE PRICING REGRESSION TESTS
    // =====================================================

    // TEST 01 - Fixed pricing

    @Test
    void addJobItem_fixedPricing() {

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
                1.0,
                result.getLabourHours()
        );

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

        assertEquals(
                2.5,
                result.getLabourHours()
        );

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
                new BigDecimal("0.00"),
                result.getLabourRate()
        );

        assertEquals(
                new BigDecimal("0.00"),
                result.getTotalAmount()
        );

        assertEquals(
                "Body Wash",
                result.getServiceDescriptionSnapshot()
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

        assertEquals(
                2.0,
                result.getLabourHours()
        );

        assertEquals(
                new BigDecimal("3000.00"),
                result.getTotalAmount()
        );
    }

    // TEST 05 - Invalid labour hours

    @Test
    void addJobItem_invalidHours() {

        dto.setLabourHours(-2.0);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.addJobItem(dto)
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                repository,
                jobRepository,
                itemRepository,
                vehicleService,
                vehiclePricingService
        );
    }

    // TEST 06 - Inactive service

    @Test
    void addJobItem_inactiveService() {

        item.setIsActive(false);

        mockJobAndItem();

        ResponseStatusException exception =
                assertThrows(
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

        ResponseStatusException exception =
                assertThrows(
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

    // TEST 08 - Use resolved catalogue price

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

        ResponseStatusException exception =
                assertThrows(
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
    // VEHICLE TYPE PRICING REGRESSION TESTS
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

        ResponseStatusException exception =
                assertThrows(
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

        ResponseStatusException exception =
                assertThrows(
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

        ResponseStatusException exception =
                assertThrows(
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

    // =====================================================
    // MEMBER03 - IMMUTABLE SNAPSHOT REGRESSION TESTS
    // =====================================================

    // TEST 16 - Authoritative description snapshot

    @Test
    void addJobItem_capturesServiceDescriptionSnapshot() {

        configureFixedSnapshotPricing();

        item.setDescription(
                "Complete exterior vehicle wash"
        );

        mockJobAndItem();
        mockVehiclePricing();
        mockSave();

        ServiceJobItemDTO result =
                service.addJobItem(dto);

        assertEquals(
                "Complete exterior vehicle wash",
                result.getServiceDescriptionSnapshot()
        );

        verify(repository).save(argThat(saved ->
                "Complete exterior vehicle wash".equals(
                        saved.getServiceDescriptionSnapshot()
                )
        ));
    }

    // TEST 17 - Fallback to service name

    @Test
    void addJobItem_usesNameWhenDescriptionMissing() {

        configureFixedSnapshotPricing();

        item.setDescription(null);

        mockJobAndItem();
        mockVehiclePricing();
        mockSave();

        ServiceJobItemDTO result =
                service.addJobItem(dto);

        assertEquals(
                "Body Wash",
                result.getServiceDescriptionSnapshot()
        );
    }

    // TEST 18 - Reject client-controlled description

    @Test
    void addJobItem_rejectsClientDescriptionSnapshot() {

        dto.setServiceDescriptionSnapshot(
                "Manipulated description"
        );

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.addJobItem(dto)
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                repository,
                jobRepository,
                itemRepository,
                vehicleService,
                vehiclePricingService
        );
    }

    // TEST 19 - Reject client-controlled labour rate

    @Test
    void addJobItem_rejectsClientLabourRate() {

        dto.setLabourRate(
                new BigDecimal("0.01")
        );

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.addJobItem(dto)
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                repository,
                jobRepository,
                itemRepository,
                vehicleService,
                vehiclePricingService
        );
    }

    // TEST 20 - Reject client-controlled total

    @Test
    void addJobItem_rejectsClientTotalAmount() {

        dto.setTotalAmount(
                new BigDecimal("0.01")
        );

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.addJobItem(dto)
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                repository,
                jobRepository,
                itemRepository,
                vehicleService,
                vehiclePricingService
        );
    }

    // TEST 21 - Reject client-controlled identifier

    @Test
    void addJobItem_rejectsClientIdentifier() {

        dto.setId(999L);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.addJobItem(dto)
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                repository,
                jobRepository,
                itemRepository,
                vehicleService,
                vehiclePricingService
        );
    }

    // TEST 22 - Snapshot survives catalogue edits
    // Mockito-level verification, not database proof.

    @Test
    void getItemsByJobId_preservesAcceptedSnapshots() {

        configureHourlySnapshotPricing("1500.00");

        item.setDescription(
                "Original service description"
        );

        dto.setLabourHours(2.0);

        mockJobAndItem();
        mockVehiclePricing();
        mockSave();

        ArgumentCaptor<ServiceJobItem> captor =
                ArgumentCaptor.forClass(
                        ServiceJobItem.class
                );

        service.addJobItem(dto);

        verify(repository).save(captor.capture());

        ServiceJobItem accepted =
                captor.getValue();

        // Simulate later catalogue changes.

        item.setName("Updated service name");

        item.setDescription(
                "Updated service description"
        );

        item.setDefaultLabourRate(
                new BigDecimal("9000.00")
        );

        pricing.setLabourRate(
                new BigDecimal("9000.00")
        );

        when(repository.findByServiceJobId(1L))
                .thenReturn(List.of(accepted));

        ServiceJobItemDTO result =
                service.getItemsByJobId(1L).get(0);

        assertEquals(
                "Original service description",
                result.getServiceDescriptionSnapshot()
        );

        assertEquals(
                2.0,
                result.getLabourHours()
        );

        assertEquals(
                new BigDecimal("1500.00"),
                result.getLabourRate()
        );

        assertEquals(
                new BigDecimal("3000.00"),
                result.getTotalAmount()
        );

        verify(vehiclePricingService, times(1))
                .resolvePricing(2L, "CAR");
    }

    // TEST 23 - HALF_UP rounding

    @Test
    void addJobItem_roundsLineTotalHalfUp() {

        configureHourlySnapshotPricing("100.01");

        dto.setLabourHours(1.5);

        mockJobAndItem();
        mockVehiclePricing();
        mockSave();

        ServiceJobItemDTO result =
                service.addJobItem(dto);

        assertEquals(
                new BigDecimal("150.02"),
                result.getTotalAmount()
        );
    }

    // TEST 24 - Reject monetary overflow

    @Test
    void addJobItem_rejectsLineTotalOverflow() {

        configureHourlySnapshotPricing(
                "99999999999999999.99"
        );

        dto.setLabourHours(2.0);

        mockJobAndItem();
        mockVehiclePricing();

        ResponseStatusException exception =
                assertThrows(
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

    // TEST 25 - Reject NaN labour hours

    @Test
    void addJobItem_rejectsNaNHours() {

        dto.setLabourHours(Double.NaN);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.addJobItem(dto)
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                repository,
                jobRepository,
                itemRepository,
                vehicleService,
                vehiclePricingService
        );
    }

    // TEST 26 - Reject infinite labour hours

    @Test
    void addJobItem_rejectsInfiniteHours() {

        dto.setLabourHours(
                Double.POSITIVE_INFINITY
        );

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.addJobItem(dto)
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                repository,
                jobRepository,
                itemRepository,
                vehicleService,
                vehiclePricingService
        );
    }

    // TEST 27 - Reject oversized description

    @Test
    void addJobItem_rejectsOversizedDescription() {

        item.setDescription(
                "A".repeat(256)
        );

        mockJobAndItem();

        ResponseStatusException exception =
                assertThrows(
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

    // TEST 28 - Accept maximum description length

    @Test
    void addJobItem_accepts255CharacterDescription() {

        configureFixedSnapshotPricing();

        String description =
                "A".repeat(255);

        item.setDescription(description);

        mockJobAndItem();
        mockVehiclePricing();
        mockSave();

        ServiceJobItemDTO result =
                service.addJobItem(dto);

        assertEquals(
                description,
                result.getServiceDescriptionSnapshot()
        );
    }

    // TEST 29 - Reject missing authoritative description

    @Test
    void addJobItem_rejectsMissingDescription() {

        item.setDescription(null);
        item.setName(" ");

        mockJobAndItem();

        ResponseStatusException exception =
                assertThrows(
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

    // TEST 30 - Reject closed Job Card mutation

    @Test
    void addJobItem_rejectsClosedJob() {

        job.setStatus(
                ServiceJob.JobStatus.CLOSED
        );

        when(jobRepository.findLockedById(1L))
                .thenReturn(Optional.of(job));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.addJobItem(dto)
                );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                repository,
                itemRepository,
                vehicleService,
                vehiclePricingService
        );
    }

    // TEST 31 - Reject cancelled Job Card mutation

    @Test
    void addJobItem_rejectsCancelledJob() {

        job.setStatus(
                ServiceJob.JobStatus.CANCELLED
        );

        when(jobRepository.findLockedById(1L))
                .thenReturn(Optional.of(job));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.addJobItem(dto)
                );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                repository,
                itemRepository,
                vehicleService,
                vehiclePricingService
        );
    }

    // TEST 32 - Reject charge rounded down to zero

    @Test
    void addJobItem_rejectsZeroRoundedCharge() {

        configureHourlySnapshotPricing("0.01");

        dto.setLabourHours(0.1);

        mockJobAndItem();
        mockVehiclePricing();

        ResponseStatusException exception =
                assertThrows(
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

    // TEST 33 - Reject removal from closed Job Card

    @Test
    void removeJobItem_rejectsClosedJob() {

        job.setStatus(
                ServiceJob.JobStatus.CLOSED
        );

        ServiceJobItem jobItem =
                new ServiceJobItem();

        jobItem.setId(10L);
        jobItem.setServiceJob(job);

        when(repository.findById(10L))
                .thenReturn(Optional.of(jobItem));

        when(jobRepository.findLockedById(1L))
                .thenReturn(Optional.of(job));

        ResponseStatusException exception =
                assertThrows(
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

    // TEST 34 - Do not fabricate legacy snapshots

    @Test
    void getItemsByJobId_doesNotFabricateLegacySnapshot() {

        ServiceJobItem legacyItem =
                new ServiceJobItem();

        legacyItem.setId(10L);
        legacyItem.setServiceJob(job);
        legacyItem.setServiceItem(item);
        legacyItem.setServiceDescriptionSnapshot(null);

        when(repository.findByServiceJobId(1L))
                .thenReturn(List.of(legacyItem));

        ServiceJobItemDTO result =
                service.getItemsByJobId(1L).get(0);

        assertNull(
                result.getServiceDescriptionSnapshot()
        );

        verifyNoInteractions(vehiclePricingService);
    }
}
