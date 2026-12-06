package com.richcomes.garage.service.service;

import com.richcomes.garage.service.dto.AddPackageToJobRequest;
import com.richcomes.garage.service.dto.AddPackageToJobResponse;
import com.richcomes.garage.service.dto.ServiceJobItemDTO;
import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.entity.ServiceItem.PricingType;
import com.richcomes.garage.service.entity.ServiceJob;
import com.richcomes.garage.service.entity.ServicePackage;
import com.richcomes.garage.service.entity.ServicePackageItem;
import com.richcomes.garage.service.repository.ServiceItemRepository;
import com.richcomes.garage.service.repository.ServiceJobRepository;
import com.richcomes.garage.service.repository.ServicePackageItemRepository;
import com.richcomes.garage.service.repository.ServicePackageRepository;
import com.richcomes.garage.service.service.impl.ServicePackageServiceImpl;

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
class ServicePackageJobIntegrationTest {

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

    @InjectMocks
    private ServicePackageServiceImpl service;

    private ServiceJob job;
    private ServicePackage servicePackage;
    private ServicePackageItem requiredItem;
    private ServicePackageItem optionalItem;
    private AddPackageToJobRequest request;

    @BeforeEach
    void setUp() {

        job = new ServiceJob();

        job.setId(1L);
        job.setStatus(ServiceJob.JobStatus.IN_PROGRESS);

        servicePackage = new ServicePackage();

        servicePackage.setId(5L);
        servicePackage.setPackageCode("PKG-001");
        servicePackage.setName("Full Service");
        servicePackage.setIsActive(true);
        servicePackage.setIsCustomizable(true);

        ServiceItem engineWash = new ServiceItem();

        engineWash.setId(20L);
        engineWash.setName("Engine Wash");
        engineWash.setServiceCode("EW-001");
        engineWash.setPricingType(PricingType.FIXED);
        engineWash.setFixedPrice(new BigDecimal("2000.00"));
        engineWash.setIsActive(true);

        ServiceItem bodyWash = new ServiceItem();

        bodyWash.setId(10L);
        bodyWash.setName("Body Wash");
        bodyWash.setServiceCode("BW-001");
        bodyWash.setPricingType(PricingType.FIXED);
        bodyWash.setFixedPrice(new BigDecimal("1500.00"));
        bodyWash.setIsActive(true);

        requiredItem = new ServicePackageItem();

        requiredItem.setId(1L);
        requiredItem.setServicePackage(servicePackage);
        requiredItem.setServiceItem(engineWash);
        requiredItem.setIsOptional(false);

        optionalItem = new ServicePackageItem();

        optionalItem.setId(2L);
        optionalItem.setServicePackage(servicePackage);
        optionalItem.setServiceItem(bodyWash);
        optionalItem.setIsOptional(true);

        request = new AddPackageToJobRequest();

        request.setServiceJobId(1L);
        request.setServicePackageId(5L);
        request.setExcludedServiceItemIds(List.of());
    }

    private void mockJobAndPackage() {

        when(jobRepository.findLockedById(1L))
                .thenReturn(Optional.of(job));

        when(repository.findLockedById(5L))
                .thenReturn(Optional.of(servicePackage));

        when(repository.findById(5L))
                .thenReturn(Optional.of(servicePackage));
    }

    private void mockPackageItems() {

        when(packageItemRepository.findByServicePackageId(5L))
                .thenReturn(
                        List.of(requiredItem, optionalItem)
                );
    }

    private void mockJobItemCreation() {

        when(jobItemService.addJobItem(
                any(ServiceJobItemDTO.class)))
                .thenAnswer(invocation -> {

                    ServiceJobItemDTO item =
                            invocation.getArgument(0);

                    if (item.getServiceItemId().equals(20L)) {

                        item.setTotalAmount(
                                new BigDecimal("2000.00")
                        );

                    } else {

                        item.setTotalAmount(
                                new BigDecimal("1500.00")
                        );
                    }

                    return item;
                });
    }

    // TEST 01 - Add complete package
    @Test
    void addPackageToJob_success() {

        mockJobAndPackage();
        mockPackageItems();
        mockJobItemCreation();

        when(jobItemService.getItemsByJobId(1L))
                .thenReturn(List.of());

        AddPackageToJobResponse result =
                service.addPackageToJob(request);

        assertEquals(1L, result.getServiceJobId());
        assertEquals(5L, result.getServicePackageId());
        assertEquals("PKG-001", result.getPackageCode());
        assertEquals(2, result.getAddedItemCount());
        assertEquals(2, result.getJobItems().size());

        assertEquals(
                new BigDecimal("3500.00"),
                result.getTotalAmount()
        );

        verify(jobItemService, times(2))
                .addJobItem(any(ServiceJobItemDTO.class));
    }

    // TEST 02 - Add customized package
    @Test
    void addPackageToJob_customizedPackage() {

        request.setExcludedServiceItemIds(
                List.of(10L)
        );

        mockJobAndPackage();
        mockPackageItems();
        mockJobItemCreation();

        when(jobItemService.getItemsByJobId(1L))
                .thenReturn(List.of());

        AddPackageToJobResponse result =
                service.addPackageToJob(request);

        assertEquals(1, result.getAddedItemCount());

        assertEquals(
                20L,
                result.getJobItems().get(0).getServiceItemId()
        );

        assertEquals(
                new BigDecimal("2000.00"),
                result.getTotalAmount()
        );

        verify(jobItemService, times(1))
                .addJobItem(any(ServiceJobItemDTO.class));
    }

    // TEST 03 - Prevent duplicate services
    @Test
    void addPackageToJob_duplicateService() {

        mockJobAndPackage();
        mockPackageItems();

        ServiceJobItemDTO existingItem =
                new ServiceJobItemDTO();

        existingItem.setServiceItemId(20L);

        when(jobItemService.getItemsByJobId(1L))
                .thenReturn(List.of(existingItem));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addPackageToJob(request)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(jobItemService, never())
                .addJobItem(any(ServiceJobItemDTO.class));
    }

    // TEST 04 - Reject completed jobs
    @Test
    void addPackageToJob_completedJob() {

        job.setStatus(ServiceJob.JobStatus.COMPLETED);

        when(jobRepository.findLockedById(1L))
                .thenReturn(Optional.of(job));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addPackageToJob(request)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verifyNoInteractions(jobItemService);
    }

    // TEST 05 - Reject inactive packages
    @Test
    void addPackageToJob_inactivePackage() {

        servicePackage.setIsActive(false);

        mockJobAndPackage();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addPackageToJob(request)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verifyNoInteractions(jobItemService);
    }

    // TEST 06 - Invalid request
    @Test
    void addPackageToJob_invalidRequest() {

        request.setServiceJobId(null);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addPackageToJob(request)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                jobRepository,
                repository,
                jobItemService
        );
    }

    // TEST 07 - Job not found
    @Test
    void addPackageToJob_jobNotFound() {

        when(jobRepository.findLockedById(1L))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addPackageToJob(request)
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );
    }

    // TEST 08 - Package not found
    @Test
    void addPackageToJob_packageNotFound() {

        when(jobRepository.findLockedById(1L))
                .thenReturn(Optional.of(job));

        when(repository.findLockedById(5L))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addPackageToJob(request)
        );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        verifyNoInteractions(jobItemService);
    }

    // TEST 09 - Reject required service exclusion
    @Test
    void addPackageToJob_excludedRequiredService() {

        request.setExcludedServiceItemIds(
                List.of(20L)
        );

        mockJobAndPackage();
        mockPackageItems();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addPackageToJob(request)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(jobItemService);
    }

    // TEST 10 - Propagate item creation failure
    @Test
    void addPackageToJob_itemCreationFailure() {

        mockJobAndPackage();
        mockPackageItems();

        when(jobItemService.getItemsByJobId(1L))
                .thenReturn(List.of());

        when(jobItemService.addJobItem(
                any(ServiceJobItemDTO.class)))
                .thenAnswer(invocation -> {

                    ServiceJobItemDTO item =
                            invocation.getArgument(0);

                    if (item.getServiceItemId().equals(20L)) {

                        item.setTotalAmount(
                                new BigDecimal("2000.00")
                        );

                        return item;
                    }

                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Service addition failed"
                    );
                });

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addPackageToJob(request)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(jobItemService, times(2))
                .addJobItem(any(ServiceJobItemDTO.class));
    }
}