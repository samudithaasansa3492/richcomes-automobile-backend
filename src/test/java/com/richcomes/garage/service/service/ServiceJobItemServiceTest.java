package com.richcomes.garage.service.service;

import com.richcomes.garage.service.dto.ServiceJobItemDTO;
import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.entity.ServiceItem.PricingType;
import com.richcomes.garage.service.entity.ServiceJob;
import com.richcomes.garage.service.entity.ServiceJobItem;
import com.richcomes.garage.service.repository.ServiceItemRepository;
import com.richcomes.garage.service.repository.ServiceJobItemRepository;
import com.richcomes.garage.service.repository.ServiceJobRepository;
import com.richcomes.garage.service.service.impl.ServiceJobItemServiceImpl;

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

    @InjectMocks
    private ServiceJobItemServiceImpl service;

    private ServiceJob job;
    private ServiceItem item;
    private ServiceJobItemDTO dto;

    @BeforeEach
    void setUp() {

        job = new ServiceJob();
        job.setId(1L);
        job.setStatus(ServiceJob.JobStatus.IN_PROGRESS);

        item = new ServiceItem();
        item.setId(2L);
        item.setName("Body Wash");
        item.setIsActive(true);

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

    private void mockSave() {

        when(repository.save(any(ServiceJobItem.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    // TEST 01 - Fixed pricing
    @Test
    void addJobItem_fixedPricing() {

        item.setPricingType(PricingType.FIXED);
        item.setFixedPrice(new BigDecimal("1500.00"));

        mockJobAndItem();
        mockSave();

        ServiceJobItemDTO result = service.addJobItem(dto);

        assertEquals(1.0, result.getLabourHours());
        assertEquals(new BigDecimal("1500.00"),
                result.getLabourRate());
        assertEquals(new BigDecimal("1500.00"),
                result.getTotalAmount());
    }

    // TEST 02 - Hourly pricing
    @Test
    void addJobItem_hourlyPricing() {

        item.setPricingType(PricingType.HOURLY);
        item.setDefaultLabourRate(new BigDecimal("2000.00"));

        dto.setLabourHours(2.5);

        mockJobAndItem();
        mockSave();

        ServiceJobItemDTO result = service.addJobItem(dto);

        assertEquals(2.5, result.getLabourHours());
        assertEquals(new BigDecimal("2000.00"),
                result.getLabourRate());
        assertEquals(new BigDecimal("5000.00"),
                result.getTotalAmount());
    }

    // TEST 03 - Free pricing
    @Test
    void addJobItem_freePricing() {

        item.setPricingType(PricingType.FREE);

        mockJobAndItem();
        mockSave();

        ServiceJobItemDTO result = service.addJobItem(dto);

        assertEquals(BigDecimal.ZERO, result.getLabourRate());
        assertEquals(BigDecimal.ZERO, result.getTotalAmount());
    }

    // TEST 04 - Default labour hours
    @Test
    void addJobItem_defaultLabourHours() {

        item.setPricingType(PricingType.HOURLY);
        item.setStandardLabourHours(2.0);
        item.setDefaultLabourRate(new BigDecimal("1500.00"));

        mockJobAndItem();
        mockSave();

        ServiceJobItemDTO result = service.addJobItem(dto);

        assertEquals(2.0, result.getLabourHours());
        assertEquals(new BigDecimal("3000.00"),
                result.getTotalAmount());
    }

    // TEST 05 - Invalid labour hours
    @Test
    void addJobItem_invalidHours() {

        item.setPricingType(PricingType.HOURLY);
        item.setDefaultLabourRate(new BigDecimal("2000.00"));

        dto.setLabourHours(-2.0);

        mockJobAndItem();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addJobItem(dto)
        );

        assertEquals(HttpStatus.BAD_REQUEST,
                exception.getStatusCode());

        verify(repository, never()).save(any(ServiceJobItem.class));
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

        assertEquals(HttpStatus.CONFLICT,
                exception.getStatusCode());

        verify(repository, never()).save(any(ServiceJobItem.class));
    }

    // TEST 07 - Reject completed job modification
    @Test
    void addJobItem_completedJob() {

        job.setStatus(ServiceJob.JobStatus.COMPLETED);

        when(jobRepository.findLockedById(1L))
                .thenReturn(Optional.of(job));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addJobItem(dto)
        );

        assertEquals(HttpStatus.CONFLICT,
                exception.getStatusCode());

        verify(repository, never()).save(any(ServiceJobItem.class));
    }

    // TEST 08 - Use catalogue price
    @Test
    void addJobItem_usesCataloguePrice() {

        item.setPricingType(PricingType.FIXED);
        item.setFixedPrice(new BigDecimal("1500.00"));

        dto.setTotalAmount(new BigDecimal("1500.00"));

        mockJobAndItem();
        mockSave();

        ServiceJobItemDTO result = service.addJobItem(dto);

        assertEquals(new BigDecimal("1500.00"),
                result.getTotalAmount());
        assertEquals(new BigDecimal("1500.00"),
                result.getLabourRate());
    }

    // TEST 09 - Remove job item
    @Test
    void removeJobItem_success() {

        ServiceJobItem jobItem = new ServiceJobItem();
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

        job.setStatus(ServiceJob.JobStatus.COMPLETED);

        ServiceJobItem jobItem = new ServiceJobItem();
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

        assertEquals(HttpStatus.CONFLICT,
                exception.getStatusCode());

        verify(repository, never()).delete(any(ServiceJobItem.class));
    }
}