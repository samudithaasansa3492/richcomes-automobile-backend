package com.richcomes.garage.service.service.impl;

import com.richcomes.garage.service.dto.ServiceJobItemDTO;
import com.richcomes.garage.service.entity.*;
import com.richcomes.garage.service.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ServiceJobItemPricingTest {
    @Test void ignoresClientPricesAndUsesLockedCatalogueSnapshot() {
        var lines = mock(ServiceJobItemRepository.class);
        var jobs = mock(ServiceJobRepository.class);
        var items = mock(ServiceItemRepository.class);
        var job = new ServiceJob();
        job.setId(1L);
        job.setStatus(ServiceJob.JobStatus.IN_PROGRESS);
        var category = new ServiceCategory();
        category.setIsActive(true);
        var item = new ServiceItem();
        item.setId(2L);
        item.setCategory(category);
        item.setName("Oil service");
        item.setIsActive(true);
        item.setDefaultLabourRate(new BigDecimal("1500.00"));
        when(jobs.findLockedById(1L)).thenReturn(Optional.of(job));
        when(items.findLockedById(2L)).thenReturn(Optional.of(item));
        when(lines.save(any())).thenAnswer(a -> a.getArgument(0));
        var input = new ServiceJobItemDTO();
        input.setServiceJobId(1L);
        input.setServiceItemId(2L);
        input.setLabourHours(2.0);
        input.setLabourRate(BigDecimal.ONE);
        input.setTotalAmount(BigDecimal.ONE);
        input.setServiceDescriptionSnapshot("Forged");
        var result = new ServiceJobItemServiceImpl(lines,jobs,items).addJobItem(input);
        assertEquals(new BigDecimal("1500.00"), result.getLabourRate());
        assertEquals(new BigDecimal("3000.00"), result.getTotalAmount());
        assertEquals("Oil service", result.getServiceDescriptionSnapshot());
        var order = inOrder(jobs, items, lines);
        order.verify(jobs).findLockedById(1L);
        order.verify(items).findLockedById(2L);
        order.verify(lines).save(any());
    }
    @Test void rejectsMutationOfCompletedJobBeforeCatalogueLookup() {
        var lines = mock(ServiceJobItemRepository.class);
        var jobs = mock(ServiceJobRepository.class);
        var items = mock(ServiceItemRepository.class);
        var job = new ServiceJob();
        job.setStatus(ServiceJob.JobStatus.COMPLETED);
        when(jobs.findLockedById(1L)).thenReturn(Optional.of(job));
        var input = new ServiceJobItemDTO();
        input.setServiceJobId(1L);
        input.setServiceItemId(2L);
        assertEquals(409, assertThrows(ResponseStatusException.class,
            () -> new ServiceJobItemServiceImpl(lines,jobs,items).addJobItem(input)).getStatusCode().value());
        verifyNoInteractions(lines,items);
    }
}
