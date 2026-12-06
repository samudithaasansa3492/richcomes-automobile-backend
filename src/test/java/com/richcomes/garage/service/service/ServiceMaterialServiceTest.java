package com.richcomes.garage.service.service;

import com.richcomes.garage.inventory.stockitem.entity.StockItem;
import com.richcomes.garage.inventory.stockitem.repository.StockItemRepository;
import com.richcomes.garage.service.dto.ServiceMaterialDTO;
import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.entity.ServiceMaterial;
import com.richcomes.garage.service.entity.ServiceMaterial.BillingType;
import com.richcomes.garage.service.repository.ServiceItemRepository;
import com.richcomes.garage.service.repository.ServiceMaterialRepository;
import com.richcomes.garage.service.service.impl.ServiceMaterialServiceImpl;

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
class ServiceMaterialServiceTest {

    @Mock
    private ServiceMaterialRepository repository;

    @Mock
    private ServiceItemRepository serviceItemRepository;

    @Mock
    private StockItemRepository stockItemRepository;

    @Mock
    private StockItem stockItem;

    @InjectMocks
    private ServiceMaterialServiceImpl service;

    private ServiceItem serviceItem;
    private ServiceMaterial material;
    private ServiceMaterialDTO dto;

    @BeforeEach
    void setUp() {

        serviceItem = new ServiceItem();

        serviceItem.setId(1L);
        serviceItem.setName("Body Wash");
        serviceItem.setServiceCode("BW-001");
        serviceItem.setIsActive(true);

        material = new ServiceMaterial();

        material.setId(100L);
        material.setServiceItem(serviceItem);
        material.setStockItem(stockItem);

        material.setRequiredQuantity(
                new BigDecimal("100")
        );

        material.setBillingType(BillingType.INCLUDED);

        dto = new ServiceMaterialDTO();

        dto.setServiceItemId(1L);
        dto.setStockItemId(15L);

        dto.setRequiredQuantity(
                new BigDecimal("100")
        );

        dto.setBillingType(BillingType.INCLUDED);
    }

    private void mockActiveItems(String unit) {

        when(serviceItemRepository.findById(1L))
                .thenReturn(Optional.of(serviceItem));

        when(stockItemRepository.findById(15L))
                .thenReturn(Optional.of(stockItem));

        when(stockItem.isActive())
                .thenReturn(true);

        when(stockItem.getUnit())
                .thenReturn(unit);
    }

    private void mockStockDetails() {

        when(stockItem.getId())
                .thenReturn(15L);

        when(stockItem.getItemName())
                .thenReturn("Car Shampoo");
    }

    private void mockSave() {

        when(repository.save(any(ServiceMaterial.class)))
                .thenAnswer(invocation ->
                        invocation.getArgument(0));
    }

    // TEST 01 - Add included material
    @Test
    void addMaterial_success() {

        mockActiveItems("ML");
        mockStockDetails();
        mockSave();

        ServiceMaterialDTO result =
                service.addMaterial(dto);

        assertEquals(1L, result.getServiceItemId());
        assertEquals(15L, result.getStockItemId());

        assertEquals(
                "Car Shampoo",
                result.getStockItemName()
        );

        assertEquals("ML", result.getUnit());

        assertEquals(
                new BigDecimal("100"),
                result.getRequiredQuantity()
        );

        assertEquals(
                BillingType.INCLUDED,
                result.getBillingType()
        );

        verify(repository)
                .save(any(ServiceMaterial.class));

        // Catalogue changes must not modify inventory
        verify(stockItemRepository, never())
                .save(any(StockItem.class));
    }

    // TEST 02 - Separate billing
    @Test
    void addMaterial_separateBilling() {

        dto.setBillingType(BillingType.SEPARATE);

        mockActiveItems("ML");
        mockSave();

        ServiceMaterialDTO result =
                service.addMaterial(dto);

        assertEquals(
                BillingType.SEPARATE,
                result.getBillingType()
        );
    }

    // TEST 03 - Reject duplicate material
    @Test
    void addMaterial_duplicateMaterial() {

        mockActiveItems("ML");

        when(repository.existsByServiceItemIdAndStockItemId(
                1L, 15L))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addMaterial(dto)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceMaterial.class));
    }

    // TEST 04 - Reject negative quantity
    @Test
    void addMaterial_negativeQuantity() {

        dto.setRequiredQuantity(
                new BigDecimal("-10")
        );

        when(serviceItemRepository.findById(1L))
                .thenReturn(Optional.of(serviceItem));

        when(stockItemRepository.findById(15L))
                .thenReturn(Optional.of(stockItem));

        when(stockItem.isActive())
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addMaterial(dto)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceMaterial.class));
    }

    // TEST 05 - Reject zero quantity
    @Test
    void addMaterial_zeroQuantity() {

        dto.setRequiredQuantity(BigDecimal.ZERO);

        when(serviceItemRepository.findById(1L))
                .thenReturn(Optional.of(serviceItem));

        when(stockItemRepository.findById(15L))
                .thenReturn(Optional.of(stockItem));

        when(stockItem.isActive())
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addMaterial(dto)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );
    }

    // TEST 06 - Valid decimal quantity
    @Test
    void addMaterial_decimalQuantity() {

        dto.setRequiredQuantity(
                new BigDecimal("0.125")
        );

        mockActiveItems("L");
        mockSave();

        ServiceMaterialDTO result =
                service.addMaterial(dto);

        assertEquals(
                new BigDecimal("0.125"),
                result.getRequiredQuantity()
        );
    }

    // TEST 07 - Reject fractional PCS quantity
    @Test
    void addMaterial_fractionalPieces() {

        dto.setRequiredQuantity(
                new BigDecimal("1.5")
        );

        mockActiveItems("PCS");

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addMaterial(dto)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceMaterial.class));
    }

    // TEST 08 - Valid PCS quantity
    @Test
    void addMaterial_wholePieces() {

        dto.setRequiredQuantity(
                new BigDecimal("2")
        );

        mockActiveItems("PCS");
        mockSave();

        ServiceMaterialDTO result =
                service.addMaterial(dto);

        assertEquals(
                new BigDecimal("2"),
                result.getRequiredQuantity()
        );
    }

    // TEST 09 - Reject inactive service
    @Test
    void addMaterial_inactiveService() {

        serviceItem.setIsActive(false);

        when(serviceItemRepository.findById(1L))
                .thenReturn(Optional.of(serviceItem));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addMaterial(dto)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verifyNoInteractions(stockItemRepository);
    }

    // TEST 10 - Reject inactive stock item
    @Test
    void addMaterial_inactiveStockItem() {

        when(serviceItemRepository.findById(1L))
                .thenReturn(Optional.of(serviceItem));

        when(stockItemRepository.findById(15L))
                .thenReturn(Optional.of(stockItem));

        when(stockItem.isActive())
                .thenReturn(false);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addMaterial(dto)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );
    }

    // TEST 11 - Reject missing billing type
    @Test
    void addMaterial_missingBillingType() {

        dto.setBillingType(null);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addMaterial(dto)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(
                repository,
                serviceItemRepository,
                stockItemRepository
        );
    }

    // TEST 12 - Get materials by service ID
    @Test
    void getMaterialsByServiceItemId_success() {

        when(serviceItemRepository.existsById(1L))
                .thenReturn(true);

        when(repository.findByServiceItemId(1L))
                .thenReturn(List.of(material));

        List<ServiceMaterialDTO> result =
                service.getMaterialsByServiceItemId(1L);

        assertEquals(1, result.size());

        assertEquals(
                "Body Wash",
                result.get(0).getServiceName()
        );
    }

    // TEST 13 - Update material quantity and billing type
    @Test
    void updateMaterial_success() {

        ServiceMaterialDTO updatedDTO =
                new ServiceMaterialDTO();

        updatedDTO.setRequiredQuantity(
                new BigDecimal("150")
        );

        updatedDTO.setBillingType(
                BillingType.SEPARATE
        );

        when(repository.findById(100L))
                .thenReturn(Optional.of(material));

        when(stockItem.isActive())
                .thenReturn(true);

        when(stockItem.getUnit())
                .thenReturn("ML");

        mockSave();

        ServiceMaterialDTO result =
                service.updateMaterial(
                        100L,
                        updatedDTO
                );

        assertEquals(
                new BigDecimal("150"),
                result.getRequiredQuantity()
        );

        assertEquals(
                BillingType.SEPARATE,
                result.getBillingType()
        );
    }

    // TEST 14 - Prevent changing stock association
    @Test
    void updateMaterial_changeStockItem() {

        ServiceMaterialDTO updatedDTO =
                new ServiceMaterialDTO();

        updatedDTO.setStockItemId(99L);

        when(repository.findById(100L))
                .thenReturn(Optional.of(material));

        when(stockItem.getId())
                .thenReturn(15L);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.updateMaterial(
                        100L,
                        updatedDTO
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceMaterial.class));
    }

    // TEST 15 - Remove material
    @Test
    void removeMaterial_success() {

        when(repository.findById(100L))
                .thenReturn(Optional.of(material));

        service.removeMaterial(100L);

        verify(repository).delete(material);

        verifyNoInteractions(stockItemRepository);
    }

    // TEST 16 - Reject unsupported quantity precision
    @Test
    void addMaterial_invalidPrecision() {

        dto.setRequiredQuantity(
                new BigDecimal("0.1234")
        );

        when(serviceItemRepository.findById(1L))
                .thenReturn(Optional.of(serviceItem));

        when(stockItemRepository.findById(15L))
                .thenReturn(Optional.of(stockItem));

        when(stockItem.isActive())
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.addMaterial(dto)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceMaterial.class));
    }
}