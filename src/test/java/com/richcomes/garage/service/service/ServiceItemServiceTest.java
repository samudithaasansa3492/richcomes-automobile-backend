package com.richcomes.garage.service.service;

import com.richcomes.garage.service.dto.ServiceItemDTO;
import com.richcomes.garage.service.entity.ServiceCategory;
import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.entity.ServiceItem.PricingType;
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

import java.math.BigDecimal;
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

    // =====================================================
    // SERVICE CODE MANAGEMENT TESTS
    // =====================================================

    // TEST 01 - Create service item with fixed pricing
    @Test
    void createServiceItem_success() {

        ServiceItemDTO dto = new ServiceItemDTO();
        dto.setServiceCode("bw-001");
        dto.setName("Body Wash");
        dto.setCategoryId(1L);
        dto.setPricingType(PricingType.FIXED);
        dto.setFixedPrice(new BigDecimal("1500.00"));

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
        assertEquals(PricingType.FIXED, result.getPricingType());
        assertEquals(new BigDecimal("1500.00"), result.getFixedPrice());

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
        item.setPricingType(PricingType.FIXED);
        item.setFixedPrice(new BigDecimal("1500.00"));

        when(repository.findByServiceCode("BW-001"))
                .thenReturn(Optional.of(item));

        ServiceItemDTO result =
                service.getServiceItemByCode("bw-001");

        assertEquals("BW-001", result.getServiceCode());
        assertEquals("Body Wash", result.getName());
        assertEquals(PricingType.FIXED, result.getPricingType());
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
        item.setPricingType(PricingType.FIXED);
        item.setFixedPrice(new BigDecimal("1500.00"));

        ServiceItemDTO dto = new ServiceItemDTO();
        dto.setServiceCode("bw-002");
        dto.setName("Body Wash");

        when(repository.findById(1L))
                .thenReturn(Optional.of(item));

        when(repository.save(any(ServiceItem.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ServiceItemDTO result =
                service.updateServiceItem(1L, dto);

        assertEquals("BW-002", result.getServiceCode());
        assertEquals(PricingType.FIXED, result.getPricingType());
        assertEquals(new BigDecimal("1500.00"), result.getFixedPrice());
    }

    // TEST 08 - Reject duplicate code during update
    @Test
    void updateServiceItem_duplicateCode() {

        ServiceItem item = new ServiceItem();
        item.setId(1L);
        item.setServiceCode("BW-001");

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

    // =====================================================
    // FLEXIBLE PRICING TESTS
    // =====================================================

    // TEST 09 - Valid hourly pricing
    @Test
    void createServiceItem_hourlyPricing_success() {

        ServiceItemDTO dto = new ServiceItemDTO();
        dto.setServiceCode("ER-001");
        dto.setName("Engine Repair");
        dto.setCategoryId(1L);
        dto.setPricingType(PricingType.HOURLY);
        dto.setStandardLabourHours(2.0);
        dto.setDefaultLabourRate(new BigDecimal("2000.00"));

        ServiceCategory category = new ServiceCategory();
        category.setId(1L);

        when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(category));

        when(repository.save(any(ServiceItem.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ServiceItemDTO result = service.createServiceItem(dto);

        assertEquals(PricingType.HOURLY, result.getPricingType());
        assertEquals(2.0, result.getStandardLabourHours());
        assertEquals(new BigDecimal("2000.00"),
                result.getDefaultLabourRate());

        assertNull(result.getFixedPrice());
    }

    // TEST 10 - Valid free service
    @Test
    void createServiceItem_freePricing_success() {

        ServiceItemDTO dto = new ServiceItemDTO();
        dto.setServiceCode("FREE-001");
        dto.setName("Free Body Wash");
        dto.setCategoryId(1L);
        dto.setPricingType(PricingType.FREE);

        ServiceCategory category = new ServiceCategory();
        category.setId(1L);

        when(categoryRepository.findById(1L))
                .thenReturn(Optional.of(category));

        when(repository.save(any(ServiceItem.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ServiceItemDTO result = service.createServiceItem(dto);

        assertEquals(PricingType.FREE, result.getPricingType());
        assertEquals(BigDecimal.ZERO, result.getFixedPrice());
        assertEquals(BigDecimal.ZERO, result.getDefaultLabourRate());
    }

    // TEST 11 - Reject missing pricing type
    @Test
    void createServiceItem_missingPricingType() {

        ServiceItemDTO dto = new ServiceItemDTO();
        dto.setServiceCode("BW-001");

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createServiceItem(dto)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

        verify(repository, never()).save(any(ServiceItem.class));
    }

    // TEST 12 - Reject negative fixed price
    @Test
    void createServiceItem_negativeFixedPrice() {

        ServiceItemDTO dto = new ServiceItemDTO();
        dto.setServiceCode("BW-001");
        dto.setPricingType(PricingType.FIXED);
        dto.setFixedPrice(new BigDecimal("-500"));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createServiceItem(dto)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

        verify(repository, never()).save(any(ServiceItem.class));
    }

    // TEST 13 - Reject invalid labour hours
    @Test
    void createServiceItem_invalidLabourHours() {

        ServiceItemDTO dto = new ServiceItemDTO();
        dto.setServiceCode("ER-001");
        dto.setPricingType(PricingType.HOURLY);
        dto.setStandardLabourHours(0.0);
        dto.setDefaultLabourRate(new BigDecimal("2000"));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createServiceItem(dto)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

        verify(repository, never()).save(any(ServiceItem.class));
    }

    // TEST 14 - Reject charges for free services
    @Test
    void createServiceItem_invalidFreePricing() {

        ServiceItemDTO dto = new ServiceItemDTO();
        dto.setServiceCode("FREE-001");
        dto.setPricingType(PricingType.FREE);
        dto.setFixedPrice(new BigDecimal("500"));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createServiceItem(dto)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

        verify(repository, never()).save(any(ServiceItem.class));
    }

    // TEST 15 - Change fixed pricing to hourly pricing
    @Test
    void updateServiceItem_changePricingType() {

        ServiceItem item = new ServiceItem();
        item.setId(1L);
        item.setPricingType(PricingType.FIXED);
        item.setFixedPrice(new BigDecimal("1500"));

        ServiceItemDTO dto = new ServiceItemDTO();
        dto.setPricingType(PricingType.HOURLY);
        dto.setStandardLabourHours(2.0);
        dto.setDefaultLabourRate(new BigDecimal("2000"));

        when(repository.findById(1L))
                .thenReturn(Optional.of(item));

        when(repository.save(any(ServiceItem.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ServiceItemDTO result =
                service.updateServiceItem(1L, dto);

        assertEquals(PricingType.HOURLY, result.getPricingType());
        assertNull(result.getFixedPrice());
        assertEquals(2.0, result.getStandardLabourHours());
        assertEquals(new BigDecimal("2000"),
                result.getDefaultLabourRate());
    }

    // TEST 16 - Preserve existing pricing
    @Test
    void updateServiceItem_preservePricing() {

        ServiceItem item = new ServiceItem();
        item.setId(1L);
        item.setPricingType(PricingType.FIXED);
        item.setFixedPrice(new BigDecimal("1500"));

        ServiceItemDTO dto = new ServiceItemDTO();
        dto.setName("Premium Body Wash");

        when(repository.findById(1L))
                .thenReturn(Optional.of(item));

        when(repository.save(any(ServiceItem.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ServiceItemDTO result =
                service.updateServiceItem(1L, dto);

        assertEquals("Premium Body Wash", result.getName());
        assertEquals(PricingType.FIXED, result.getPricingType());
        assertEquals(new BigDecimal("1500"), result.getFixedPrice());
    }
}