package com.richcomes.garage.service.service;

import com.richcomes.garage.service.dto.ServicePackageDTO;
import com.richcomes.garage.service.dto.ServicePackageItemDTO;
import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.entity.ServiceItem.PricingType;
import com.richcomes.garage.service.entity.ServicePackage;
import com.richcomes.garage.service.entity.ServicePackageItem;
import com.richcomes.garage.service.repository.ServiceItemRepository;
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
class ServicePackageServiceTest {

    @Mock
    private ServicePackageRepository repository;

    @Mock
    private ServicePackageItemRepository packageItemRepository;

    @Mock
    private ServiceItemRepository serviceItemRepository;

    @InjectMocks
    private ServicePackageServiceImpl service;

    private ServicePackage servicePackage;
    private ServiceItem bodyWash;
    private ServiceItem engineWash;
    private ServicePackageItem requiredItem;
    private ServicePackageItem optionalItem;
    private ServicePackageDTO dto;

    @BeforeEach
    void setUp() {

        servicePackage = new ServicePackage();

        servicePackage.setId(1L);
        servicePackage.setPackageCode("PKG-001");
        servicePackage.setName("Full Service");
        servicePackage.setIsActive(true);
        servicePackage.setIsCustomizable(true);

        bodyWash = new ServiceItem();
        bodyWash.setId(10L);
        bodyWash.setServiceCode("BW-001");
        bodyWash.setName("Body Wash");
        bodyWash.setPricingType(PricingType.FIXED);
        bodyWash.setFixedPrice(new BigDecimal("1500.00"));
        bodyWash.setIsActive(true);

        engineWash = new ServiceItem();
        engineWash.setId(20L);
        engineWash.setServiceCode("EW-001");
        engineWash.setName("Engine Wash");
        engineWash.setPricingType(PricingType.FIXED);
        engineWash.setFixedPrice(new BigDecimal("2000.00"));
        engineWash.setIsActive(true);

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

        dto = new ServicePackageDTO();
        dto.setPackageCode("pkg-001");
        dto.setName("Full Service");
        dto.setIsCustomizable(true);
        dto.setIsActive(true);

        dto.setItems(List.of(
                createItemDTO(20L, false),
                createItemDTO(10L, true)
        ));
    }

    private ServicePackageItemDTO createItemDTO(
            Long serviceId,
            boolean optional) {

        ServicePackageItemDTO item =
                new ServicePackageItemDTO();

        item.setServiceItemId(serviceId);
        item.setIsOptional(optional);

        return item;
    }

    private void mockPackageLookup() {

        when(repository.findById(1L))
                .thenReturn(Optional.of(servicePackage));

        when(packageItemRepository.findByServicePackageId(1L))
                .thenReturn(List.of(requiredItem, optionalItem));
    }

    private void mockPackageCreation() {

        when(serviceItemRepository.findById(10L))
                .thenReturn(Optional.of(bodyWash));

        when(serviceItemRepository.findById(20L))
                .thenReturn(Optional.of(engineWash));

        when(repository.save(any(ServicePackage.class)))
                .thenAnswer(invocation -> {

                    ServicePackage saved =
                            invocation.getArgument(0);

                    saved.setId(1L);

                    return saved;
                });

        when(packageItemRepository.saveAll(anyList()))
                .thenAnswer(invocation ->
                        invocation.getArgument(0));
    }

    // TEST 01 - Create package successfully
    @Test
    void createPackage_success() {

        mockPackageCreation();

        ServicePackageDTO result =
                service.createPackage(dto);

        assertEquals("PKG-001", result.getPackageCode());
        assertEquals("Full Service", result.getName());
        assertTrue(result.getIsActive());
        assertEquals(2, result.getItems().size());

        assertEquals(
                new BigDecimal("3500.00"),
                result.getTotalPrice()
        );

        verify(repository)
                .save(any(ServicePackage.class));

        verify(packageItemRepository)
                .saveAll(anyList());
    }

    // TEST 02 - Reject duplicate package code
    @Test
    void createPackage_duplicateCode() {

        when(repository.existsByPackageCode("PKG-001"))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createPackage(dto)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServicePackage.class));
    }

    // TEST 03 - Reject empty package
    @Test
    void createPackage_emptyItems() {

        dto.setItems(List.of());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createPackage(dto)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );
    }

    // TEST 04 - Reject duplicate service items
    @Test
    void createPackage_duplicateServices() {

        dto.setItems(List.of(
                createItemDTO(10L, false),
                createItemDTO(10L, false)
        ));

        when(serviceItemRepository.findById(10L))
                .thenReturn(Optional.of(bodyWash));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createPackage(dto)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServicePackage.class));
    }

    // TEST 05 - Reject inactive services
    @Test
    void createPackage_inactiveService() {

        engineWash.setIsActive(false);

        when(serviceItemRepository.findById(20L))
                .thenReturn(Optional.of(engineWash));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createPackage(dto)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );
    }

    // TEST 06 - Calculate package with hourly pricing
    @Test
    void getPackage_hourlyPricing() {

        engineWash.setPricingType(PricingType.HOURLY);
        engineWash.setStandardLabourHours(2.0);
        engineWash.setDefaultLabourRate(
                new BigDecimal("2000.00")
        );

        mockPackageLookup();

        ServicePackageDTO result =
                service.getPackageById(1L);

        assertEquals(
                new BigDecimal("5500.00"),
                result.getTotalPrice()
        );
    }

    // TEST 07 - Calculate package with free service
    @Test
    void getPackage_freeService() {

        bodyWash.setPricingType(PricingType.FREE);
        bodyWash.setFixedPrice(BigDecimal.ZERO);

        mockPackageLookup();

        ServicePackageDTO result =
                service.getPackageById(1L);

        assertEquals(
                new BigDecimal("2000.00"),
                result.getTotalPrice()
        );
    }

    // TEST 08 - Customize package
    @Test
    void customizePackage_removeOptionalService() {

        mockPackageLookup();

        ServicePackageDTO result =
                service.customizePackage(
                        1L,
                        List.of(10L)
                );

        assertEquals(1, result.getItems().size());

        assertEquals(
                20L,
                result.getItems().get(0).getServiceItemId()
        );

        assertEquals(
                new BigDecimal("2000.00"),
                result.getTotalPrice()
        );

        verify(repository, never())
                .save(any(ServicePackage.class));

        verify(packageItemRepository, never())
                .saveAll(anyList());

        verify(packageItemRepository, never())
                .deleteByServicePackageId(anyLong());
    }

    // TEST 09 - Prevent required service removal
    @Test
    void customizePackage_removeRequiredService() {

        mockPackageLookup();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.customizePackage(
                        1L,
                        List.of(20L)
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );
    }

    // TEST 10 - Reject non-customizable package changes
    @Test
    void customizePackage_notCustomizable() {

        servicePackage.setIsCustomizable(false);

        when(repository.findById(1L))
                .thenReturn(Optional.of(servicePackage));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.customizePackage(
                        1L,
                        List.of(10L)
                )
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verifyNoInteractions(packageItemRepository);
    }

    // TEST 11 - Reject invalid excluded service
    @Test
    void customizePackage_unknownService() {

        mockPackageLookup();

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.customizePackage(
                        1L,
                        List.of(999L)
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );
    }

    // TEST 12 - Reject inactive package
    @Test
    void customizePackage_inactivePackage() {

        servicePackage.setIsActive(false);

        when(repository.findById(1L))
                .thenReturn(Optional.of(servicePackage));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.customizePackage(
                        1L,
                        List.of(10L)
                )
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );
    }

    // TEST 13 - Find package by code
    @Test
    void getPackageByCode_success() {

        when(repository.findByPackageCode("PKG-001"))
                .thenReturn(Optional.of(servicePackage));

        when(packageItemRepository.findByServicePackageId(1L))
                .thenReturn(List.of(requiredItem, optionalItem));

        ServicePackageDTO result =
                service.getPackageByCode("pkg-001");

        assertEquals("PKG-001", result.getPackageCode());

        assertEquals(
                new BigDecimal("3500.00"),
                result.getTotalPrice()
        );
    }

    // TEST 14 - Update package details
    @Test
    void updatePackage_success() {

        ServicePackageDTO updatedDTO =
                new ServicePackageDTO();

        updatedDTO.setName("Premium Full Service");

        when(repository.findLockedById(1L))
                .thenReturn(Optional.of(servicePackage));

        when(packageItemRepository.findByServicePackageId(1L))
                .thenReturn(List.of(requiredItem, optionalItem));

        when(repository.saveAndFlush(any(ServicePackage.class)))
                .thenAnswer(invocation ->
                        invocation.getArgument(0));

        ServicePackageDTO result =
                service.updatePackage(1L, updatedDTO);

        assertEquals(
                "Premium Full Service",
                result.getName()
        );

        assertEquals(
                new BigDecimal("3500.00"),
                result.getTotalPrice()
        );
    }

    // TEST 15 - Deactivate package
    @Test
    void deactivatePackage_success() {

        when(repository.findLockedById(1L))
                .thenReturn(Optional.of(servicePackage));

        service.deactivatePackage(1L);

        assertFalse(servicePackage.getIsActive());

        verify(repository).save(servicePackage);
    }
}