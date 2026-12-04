package com.richcomes.garage.service.service;

import com.richcomes.garage.service.dto.ServiceItemDTO;
import com.richcomes.garage.service.entity.ServiceCategory;
import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.repository.ServiceCategoryRepository;
import com.richcomes.garage.service.repository.ServiceItemRepository;
import com.richcomes.garage.service.service.impl.ServiceItemServiceImpl;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ServiceItemServiceTest {

    @Mock
    private ServiceItemRepository repository;

    @Mock
    private ServiceCategoryRepository categoryRepository;

    @InjectMocks
    private ServiceItemServiceImpl service;

    // TEST 01 - Create service item
    @Test
    void createServiceItem_success() {

        ServiceItemDTO dto = new ServiceItemDTO();
        dto.setServiceCode("bw-001");
        dto.setName("Body Wash");
        dto.setCategoryId(1L);

        ServiceCategory category = new ServiceCategory();
        category.setId(1L);
        category.setName("Washing");

        when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(category));

        when(repository.save(any(ServiceItem.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ServiceItemDTO result = service.createServiceItem(dto);

        assertEquals("BW-001", result.getServiceCode());
        assertEquals("Body Wash", result.getName());
        assertTrue(result.getIsActive());

        verify(repository).save(any(ServiceItem.class));
    }

    // TEST 02 - Reject duplicate service code
    @Test
    void createServiceItem_duplicateCode() {

        ServiceItemDTO dto = new ServiceItemDTO();
        dto.setServiceCode("BW-001");

        when(repository.existsByServiceCode("BW-001"))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createServiceItem(dto)
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        verify(repository, never()).save(any(ServiceItem.class));
    }

    // TEST 03 - Reject empty service code
    @Test
    void createServiceItem_emptyCode() {

        ServiceItemDTO dto = new ServiceItemDTO();
        dto.setServiceCode("");

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createServiceItem(dto)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }

    // TEST 04 - Reject invalid service code
    @Test
    void createServiceItem_invalidCode() {

        ServiceItemDTO dto = new ServiceItemDTO();
        dto.setServiceCode("BW@001");

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createServiceItem(dto)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }

    // TEST 05 - Find service by code
    @Test
    void getServiceItemByCode_success() {

        ServiceItem item = new ServiceItem();
        item.setServiceCode("BW-001");
        item.setName("Body Wash");

        when(repository.findByServiceCode("BW-001"))
                .thenReturn(Optional.of(item));

        ServiceItemDTO result = service.getServiceItemByCode("bw-001");

        assertEquals("BW-001", result.getServiceCode());
        assertEquals("Body Wash", result.getName());
    }

    // TEST 06 - Service code not found
    @Test
    void getServiceItemByCode_notFound() {

        when(repository.findByServiceCode("BW-999"))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.getServiceItemByCode("BW-999")
        );

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
    }

    // TEST 07 - Update service code
    @Test
    void updateServiceItem_success() {

        ServiceItem item = new ServiceItem();
        item.setId(1L);
        item.setServiceCode("BW-001");

        ServiceItemDTO dto = new ServiceItemDTO();
        dto.setServiceCode("bw-002");
        dto.setName("Body Wash");

        when(repository.findById(1L))
                .thenReturn(Optional.of(item));

        when(repository.save(any(ServiceItem.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ServiceItemDTO result = service.updateServiceItem(1L, dto);

        assertEquals("BW-002", result.getServiceCode());
    }

    // TEST 08 - Reject duplicate code during update
    @Test
    void updateServiceItem_duplicateCode() {

        ServiceItem item = new ServiceItem();
        item.setId(1L);

        ServiceItemDTO dto = new ServiceItemDTO();
        dto.setServiceCode("BW-002");

        when(repository.findById(1L))
                .thenReturn(Optional.of(item));

        when(repository.existsByServiceCodeAndIdNot("BW-002", 1L))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.updateServiceItem(1L, dto)
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        verify(repository, never()).save(any(ServiceItem.class));
    }
}