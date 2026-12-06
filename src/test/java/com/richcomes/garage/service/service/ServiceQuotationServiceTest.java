package com.richcomes.garage.service.service;

import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;

import com.richcomes.garage.inventory.stockitem.entity.StockItem;
import com.richcomes.garage.inventory.stockitem.repository.StockItemRepository;

import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.enums.VehicleStatus;
import com.richcomes.garage.vehicle.service.VehicleService;

import com.richcomes.garage.service.dto.ServiceQuotationDTO;
import com.richcomes.garage.service.dto.ServiceQuotationItemDTO;
import com.richcomes.garage.service.dto.ServiceVehiclePricingDTO;

import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.entity.ServiceItem.PricingType;
import com.richcomes.garage.service.entity.ServiceMaterial;
import com.richcomes.garage.service.entity.ServiceMaterial.BillingType;
import com.richcomes.garage.service.entity.ServiceQuotation;
import com.richcomes.garage.service.entity.ServiceQuotation.QuotationStatus;
import com.richcomes.garage.service.entity.ServiceQuotationItem;
import com.richcomes.garage.service.entity.ServiceQuotationItem.ItemType;

import com.richcomes.garage.service.repository.ServiceQuotationRepository;
import com.richcomes.garage.service.repository.ServiceQuotationItemRepository;
import com.richcomes.garage.service.repository.ServiceItemRepository;
import com.richcomes.garage.service.repository.ServiceMaterialRepository;

import com.richcomes.garage.service.service.impl.ServiceQuotationServiceImpl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ServiceQuotationServiceTest {

    @Mock
    private ServiceQuotationRepository quotationRepository;

    @Mock
    private ServiceQuotationItemRepository quotationItemRepository;

    @Mock
    private ServiceItemRepository serviceItemRepository;

    @Mock
    private ServiceMaterialRepository materialRepository;

    @Mock
    private StockItemRepository stockItemRepository;

    @Mock
    private ServiceVehiclePricingService pricingService;

    @Mock
    private VehicleService vehicleService;

    @InjectMocks
    private ServiceQuotationServiceImpl service;

    private Customer customer;
    private Vehicle vehicle;
    private ServiceItem serviceItem;
    private ServiceVehiclePricingDTO pricing;
    private ServiceQuotationDTO request;
    private ServiceQuotationItemDTO requestItem;

    private LocalDate today() {

        return LocalDate.now(
                ZoneId.of("Asia/Colombo")
        );
    }

    @BeforeEach
    void setUp() {

        customer = new Customer();

        ReflectionTestUtils.setField(
                customer,
                "id",
                1L
        );

        customer.setStatus(CustomerStatus.ACTIVE);

        vehicle = new Vehicle();

        ReflectionTestUtils.setField(
                vehicle,
                "id",
                2L
        );

        vehicle.setCustomer(customer);
        vehicle.setStatus(VehicleStatus.ACTIVE);
        vehicle.setVehicleType("CAR");

        serviceItem = new ServiceItem();

        serviceItem.setId(3L);
        serviceItem.setServiceCode("SRV-001");
        serviceItem.setName("Full Service");
        serviceItem.setIsActive(true);
        serviceItem.setPricingType(PricingType.FIXED);

        serviceItem.setFixedPrice(
                new BigDecimal("5000.00")
        );

        pricing = new ServiceVehiclePricingDTO();

        pricing.setPricingType(PricingType.FIXED);

        pricing.setFixedPrice(
                new BigDecimal("5000.00")
        );

        requestItem = new ServiceQuotationItemDTO();

        requestItem.setItemType(ItemType.SERVICE);
        requestItem.setServiceItemId(3L);

        request = new ServiceQuotationDTO();

        request.setCustomerId(1L);
        request.setVehicleId(2L);
        request.setValidUntil(today().plusDays(7));
        request.setItems(List.of(requestItem));
    }

    // COMMON MOCKS

    private void mockVehicle() {

        when(vehicleService.getVehicleEntityById(2L))
                .thenReturn(vehicle);
    }

    private void mockServicePricing() {

        mockVehicle();

        when(serviceItemRepository.findById(3L))
                .thenReturn(Optional.of(serviceItem));

        when(pricingService.resolvePricing(3L, "CAR"))
                .thenReturn(pricing);
    }

    private void mockNoMaterials() {

        when(materialRepository.findByServiceItemId(3L))
                .thenReturn(List.of());
    }

    private void mockSave() {

        when(quotationRepository.save(
                any(ServiceQuotation.class)
        )).thenAnswer(invocation -> {

            ServiceQuotation quotation =
                    invocation.getArgument(0);

            quotation.setId(100L);

            return quotation;
        });

        when(quotationItemRepository.saveAll(
                anyList()
        )).thenAnswer(invocation ->
                invocation.getArgument(0)
        );
    }

    // CREATE EXISTING QUOTATION

    private ServiceQuotation existingQuotation(
            QuotationStatus status) {

        ServiceQuotation quotation =
                new ServiceQuotation();

        quotation.setId(100L);
        quotation.setQuotationNo("QT-TEST-001");

        quotation.setCustomerId(1L);
        quotation.setVehicleId(2L);

        quotation.setStatus(status);
        quotation.setValidUntil(today().plusDays(7));

        quotation.setServiceTotal(
                new BigDecimal("5000.00")
        );

        quotation.setMaterialsTotal(
                new BigDecimal("0.00")
        );

        quotation.setTotalAmount(
                new BigDecimal("5000.00")
        );

        return quotation;
    }

    // CREATE EXISTING QUOTATION LINE

    private ServiceQuotationItem savedLine(
            ServiceQuotation quotation) {

        ServiceQuotationItem line =
                new ServiceQuotationItem();

        line.setQuotation(quotation);
        line.setItemType(ItemType.SERVICE);
        line.setServiceItemId(3L);
        line.setQuantity(BigDecimal.ONE);

        line.setUnitPrice(
                new BigDecimal("5000.00")
        );

        line.setTotalAmount(
                new BigDecimal("5000.00")
        );

        line.setPricingType(PricingType.FIXED);

        return line;
    }

    // TEST 01 - CREATE FIXED PRICE QUOTATION

    @Test
    void createQuotation_fixedPrice() {

        mockServicePricing();
        mockNoMaterials();
        mockSave();

        ServiceQuotationDTO result =
                service.createQuotation(request);

        assertEquals(
                QuotationStatus.DRAFT,
                result.getStatus()
        );

        assertTrue(
                result.getQuotationNo().startsWith("QT-")
        );

        assertEquals(
                new BigDecimal("5000.00"),
                result.getServiceTotal()
        );

        assertEquals(
                new BigDecimal("5000.00"),
                result.getTotalAmount()
        );

        assertEquals(1, result.getItems().size());
    }

    // TEST 02 - HOURLY PRICING

    @Test
    void createQuotation_hourlyPricing() {

        pricing.setPricingType(PricingType.HOURLY);

        pricing.setLabourRate(
                new BigDecimal("1500.00")
        );

        requestItem.setQuantity(
                new BigDecimal("2.5")
        );

        mockServicePricing();
        mockNoMaterials();
        mockSave();

        ServiceQuotationDTO result =
                service.createQuotation(request);

        assertEquals(
                new BigDecimal("3750.00"),
                result.getTotalAmount()
        );
    }

    // TEST 03 - FREE SERVICE

    @Test
    void createQuotation_freeService() {

        pricing.setPricingType(PricingType.FREE);

        mockServicePricing();
        mockNoMaterials();
        mockSave();

        ServiceQuotationDTO result =
                service.createQuotation(request);

        assertEquals(
                new BigDecimal("0.00"),
                result.getTotalAmount()
        );
    }

    // TEST 04 - VEHICLE SPECIFIC PRICE

    @Test
    void createQuotation_vehicleSpecificPrice() {

        pricing.setFixedPrice(
                new BigDecimal("6500.00")
        );

        mockServicePricing();
        mockNoMaterials();
        mockSave();

        ServiceQuotationDTO result =
                service.createQuotation(request);

        assertEquals(
                new BigDecimal("6500.00"),
                result.getTotalAmount()
        );

        verify(pricingService)
                .resolvePricing(3L, "CAR");
    }

    // TEST 05 - IGNORE CLIENT PRICE

    @Test
    void createQuotation_ignoresClientPrice() {

        requestItem.setUnitPrice(
                new BigDecimal("1.00")
        );

        requestItem.setTotalAmount(
                new BigDecimal("1.00")
        );

        request.setTotalAmount(
                new BigDecimal("1.00")
        );

        mockServicePricing();
        mockNoMaterials();
        mockSave();

        ServiceQuotationDTO result =
                service.createQuotation(request);

        assertEquals(
                new BigDecimal("5000.00"),
                result.getTotalAmount()
        );
    }

    // TEST 06 - SEPARATE MATERIAL

    @Test
    void createQuotation_separateMaterial() {

        StockItem stockItem = new StockItem();

        stockItem.setId(10L);
        stockItem.setItemCode("OIL-001");
        stockItem.setItemName("Engine Oil");
        stockItem.setUnit("L");
        stockItem.setActive(true);

        stockItem.setSellingPrice(
                new BigDecimal("1500.00")
        );

        ServiceMaterial material =
                new ServiceMaterial();

        material.setServiceItem(serviceItem);
        material.setStockItem(stockItem);

        material.setRequiredQuantity(
                new BigDecimal("3.5")
        );

        material.setBillingType(BillingType.SEPARATE);

        mockServicePricing();
        mockSave();

        when(materialRepository.findByServiceItemId(3L))
                .thenReturn(List.of(material));

        ServiceQuotationDTO result =
                service.createQuotation(request);

        assertEquals(
                new BigDecimal("5250.00"),
                result.getMaterialsTotal()
        );

        assertEquals(
                new BigDecimal("10250.00"),
                result.getTotalAmount()
        );

        assertEquals(2, result.getItems().size());
    }

    // TEST 07 - INCLUDED MATERIAL

    @Test
    void createQuotation_includedMaterial() {

        StockItem stockItem = new StockItem();

        stockItem.setId(10L);
        stockItem.setItemCode("MAT-001");
        stockItem.setItemName("Cleaning Material");
        stockItem.setUnit("PCS");
        stockItem.setActive(true);

        stockItem.setSellingPrice(
                new BigDecimal("500.00")
        );

        ServiceMaterial material =
                new ServiceMaterial();

        material.setServiceItem(serviceItem);
        material.setStockItem(stockItem);

        material.setRequiredQuantity(
                BigDecimal.ONE
        );

        material.setBillingType(BillingType.INCLUDED);

        mockServicePricing();
        mockSave();

        when(materialRepository.findByServiceItemId(3L))
                .thenReturn(List.of(material));

        ServiceQuotationDTO result =
                service.createQuotation(request);

        assertEquals(
                new BigDecimal("0.00"),
                result.getMaterialsTotal()
        );

        assertEquals(
                new BigDecimal("5000.00"),
                result.getTotalAmount()
        );

        assertEquals(2, result.getItems().size());
    }

    // TEST 08 - STANDALONE MATERIAL

    @Test
    void createQuotation_standaloneMaterial() {

        StockItem stockItem = new StockItem();

        stockItem.setId(10L);
        stockItem.setItemCode("FLT-001");
        stockItem.setItemName("Oil Filter");
        stockItem.setUnit("PCS");
        stockItem.setActive(true);

        stockItem.setSellingPrice(
                new BigDecimal("750.00")
        );

        ServiceQuotationItemDTO materialItem =
                new ServiceQuotationItemDTO();

        materialItem.setItemType(ItemType.MATERIAL);
        materialItem.setStockItemId(10L);

        materialItem.setQuantity(
                new BigDecimal("2")
        );

        request.setItems(
                List.of(requestItem, materialItem)
        );

        mockServicePricing();
        mockNoMaterials();
        mockSave();

        when(stockItemRepository.findById(10L))
                .thenReturn(Optional.of(stockItem));

        ServiceQuotationDTO result =
                service.createQuotation(request);

        assertEquals(
                new BigDecimal("1500.00"),
                result.getMaterialsTotal()
        );

        assertEquals(
                new BigDecimal("6500.00"),
                result.getTotalAmount()
        );
    }

    // TEST 09 - CUSTOMER VEHICLE MISMATCH

    @Test
    void createQuotation_customerMismatch() {

        request.setCustomerId(999L);

        mockVehicle();

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.createQuotation(request)
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(quotationRepository);
    }

    // TEST 10 - INACTIVE VEHICLE

    @Test
    void createQuotation_inactiveVehicle() {

        vehicle.setStatus(null);

        mockVehicle();

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.createQuotation(request)
                );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );
    }

    // TEST 11 - EXPIRED VALIDITY DATE

    @Test
    void createQuotation_invalidValidityDate() {

        request.setValidUntil(
                today().minusDays(1)
        );

        mockVehicle();

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.createQuotation(request)
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );
    }

    // TEST 12 - INVALID LABOUR QUANTITY

    @Test
    void createQuotation_invalidQuantity() {

        pricing.setPricingType(PricingType.HOURLY);

        pricing.setLabourRate(
                new BigDecimal("1500.00")
        );

        requestItem.setQuantity(
                new BigDecimal("-2")
        );

        mockServicePricing();

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.createQuotation(request)
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(quotationRepository);
    }

    // TEST 13 - EMPTY QUOTATION

    @Test
    void createQuotation_emptyItems() {

        request.setItems(List.of());

        mockVehicle();

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.createQuotation(request)
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );
    }

    // TEST 14 - UPDATE DRAFT NOTES

    @Test
    void updateQuotation_draftNotes() {

        ServiceQuotation quotation =
                existingQuotation(QuotationStatus.DRAFT);

        ServiceQuotationDTO update =
                new ServiceQuotationDTO();

        update.setNotes("Updated customer notes");

        mockVehicle();

        when(quotationRepository.findLockedById(100L))
                .thenReturn(Optional.of(quotation));

        when(quotationRepository.saveAndFlush(quotation))
                .thenReturn(quotation);

        when(quotationItemRepository
                .findByQuotationIdOrderByIdAsc(100L))
                .thenReturn(List.of(savedLine(quotation)));

        ServiceQuotationDTO result =
                service.updateQuotation(100L, update);

        assertEquals(
                "Updated customer notes",
                result.getNotes()
        );

        assertEquals(
                new BigDecimal("5000.00"),
                result.getTotalAmount()
        );

        verifyNoInteractions(pricingService);

        verify(quotationItemRepository, never())
                .deleteByQuotationId(anyLong());
    }

    // TEST 15 - REJECT ISSUED QUOTATION UPDATE

    @Test
    void updateQuotation_issuedQuotationRejected() {

        ServiceQuotation quotation =
                existingQuotation(QuotationStatus.ISSUED);

        when(quotationRepository.findLockedById(100L))
                .thenReturn(Optional.of(quotation));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.updateQuotation(
                                100L,
                                new ServiceQuotationDTO()
                        )
                );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );
    }

    // TEST 16 - ISSUE QUOTATION

    @Test
    void issueQuotation_success() {

        ServiceQuotation quotation =
                existingQuotation(QuotationStatus.DRAFT);

        mockVehicle();

        when(quotationRepository.findLockedById(100L))
                .thenReturn(Optional.of(quotation));

        when(quotationItemRepository
                .findByQuotationIdOrderByIdAsc(100L))
                .thenReturn(List.of(savedLine(quotation)));

        when(quotationRepository.saveAndFlush(quotation))
                .thenReturn(quotation);

        ServiceQuotationDTO result =
                service.issueQuotation(100L);

        assertEquals(
                QuotationStatus.ISSUED,
                result.getStatus()
        );

        verifyNoInteractions(pricingService);
    }

    // TEST 17 - REJECT EXPIRED QUOTATION ISSUE

    @Test
    void issueQuotation_expiredQuotationRejected() {

        ServiceQuotation quotation =
                existingQuotation(QuotationStatus.DRAFT);

        quotation.setValidUntil(
                today().minusDays(1)
        );

        when(quotationRepository.findLockedById(100L))
                .thenReturn(Optional.of(quotation));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.issueQuotation(100L)
                );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );
    }

    // TEST 18 - CANCEL QUOTATION

    @Test
    void cancelQuotation_success() {

        ServiceQuotation quotation =
                existingQuotation(QuotationStatus.ISSUED);

        when(quotationRepository.findLockedById(100L))
                .thenReturn(Optional.of(quotation));

        when(quotationRepository.saveAndFlush(quotation))
                .thenReturn(quotation);

        when(quotationItemRepository
                .findByQuotationIdOrderByIdAsc(100L))
                .thenReturn(List.of(savedLine(quotation)));

        ServiceQuotationDTO result =
                service.cancelQuotation(100L);

        assertEquals(
                QuotationStatus.CANCELLED,
                result.getStatus()
        );
    }

    // TEST 19 - HISTORICAL PRICE PRESERVATION

    @Test
    void getQuotationById_preservesHistoricalPrice() {

        ServiceQuotation quotation =
                existingQuotation(QuotationStatus.ISSUED);

        when(quotationRepository.findById(100L))
                .thenReturn(Optional.of(quotation));

        when(quotationItemRepository
                .findByQuotationIdOrderByIdAsc(100L))
                .thenReturn(List.of(savedLine(quotation)));

        ServiceQuotationDTO result =
                service.getQuotationById(100L);

        assertEquals(
                new BigDecimal("5000.00"),
                result.getTotalAmount()
        );

        assertEquals(
                new BigDecimal("5000.00"),
                result.getItems().getFirst().getUnitPrice()
        );

        verifyNoInteractions(
                pricingService,
                serviceItemRepository,
                stockItemRepository
        );
    }

    // TEST 20 - INVALID SEARCH DATE RANGE

    @Test
    void searchQuotations_invalidDateRange() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.searchQuotations(
                                null,
                                null,
                                null,
                                null,
                                today(),
                                today().minusDays(1),
                                PageRequest.of(0, 20)
                        )
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(quotationRepository);
    }
}