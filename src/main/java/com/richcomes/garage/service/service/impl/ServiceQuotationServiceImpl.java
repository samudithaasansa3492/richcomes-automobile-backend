package com.richcomes.garage.service.service.impl;

import com.richcomes.garage.service.dto.ServiceQuotationDTO;
import com.richcomes.garage.service.dto.ServiceQuotationItemDTO;
import com.richcomes.garage.service.dto.ServiceVehiclePricingDTO;

import com.richcomes.garage.service.entity.ServiceQuotation;
import com.richcomes.garage.service.entity.ServiceQuotation.QuotationStatus;
import com.richcomes.garage.service.entity.ServiceQuotationItem;
import com.richcomes.garage.service.entity.ServiceQuotationItem.ItemType;
import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.entity.ServiceMaterial;
import com.richcomes.garage.service.entity.ServiceMaterial.BillingType;

import com.richcomes.garage.service.repository.ServiceQuotationRepository;
import com.richcomes.garage.service.repository.ServiceQuotationItemRepository;
import com.richcomes.garage.service.repository.ServiceItemRepository;
import com.richcomes.garage.service.repository.ServiceMaterialRepository;

import com.richcomes.garage.service.service.ServiceQuotationService;
import com.richcomes.garage.service.service.ServiceVehiclePricingService;

import com.richcomes.garage.inventory.stockitem.entity.StockItem;
import com.richcomes.garage.inventory.stockitem.repository.StockItemRepository;

import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.enums.VehicleStatus;
import com.richcomes.garage.vehicle.service.VehicleService;
import com.richcomes.garage.customer.enums.CustomerStatus;

import jakarta.persistence.criteria.Predicate;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
@Transactional
public class ServiceQuotationServiceImpl
        implements ServiceQuotationService {

    private static final BigDecimal MAX_AMOUNT =
            new BigDecimal("99999999999999999.99");

    private static final BigDecimal MAX_QUANTITY =
            new BigDecimal("99999999999.999");

    private static final BigDecimal ZERO =
            new BigDecimal("0.00");

    private final ServiceQuotationRepository quotationRepository;
    private final ServiceQuotationItemRepository quotationItemRepository;
    private final ServiceItemRepository serviceItemRepository;
    private final ServiceMaterialRepository materialRepository;
    private final StockItemRepository stockItemRepository;
    private final ServiceVehiclePricingService pricingService;
    private final VehicleService vehicleService;

    public ServiceQuotationServiceImpl(
            ServiceQuotationRepository quotationRepository,
            ServiceQuotationItemRepository quotationItemRepository,
            ServiceItemRepository serviceItemRepository,
            ServiceMaterialRepository materialRepository,
            StockItemRepository stockItemRepository,
            ServiceVehiclePricingService pricingService,
            VehicleService vehicleService) {

        this.quotationRepository = quotationRepository;
        this.quotationItemRepository = quotationItemRepository;
        this.serviceItemRepository = serviceItemRepository;
        this.materialRepository = materialRepository;
        this.stockItemRepository = stockItemRepository;
        this.pricingService = pricingService;
        this.vehicleService = vehicleService;
    }

    // ERROR HANDLING

    private ResponseStatusException badRequest(String message) {

        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                message
        );
    }

    private ResponseStatusException notFound(String message) {

        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                message
        );
    }

    private ResponseStatusException conflict(String message) {

        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                message
        );
    }

    // CURRENT DATE

    private LocalDate today() {

        return LocalDate.now(
                ZoneId.of("Asia/Colombo")
        );
    }

    // GENERATE QUOTATION NUMBER

    private String generateQuotationNo() {

        return "QT-" + UUID.randomUUID()
                .toString()
                .toUpperCase(Locale.ROOT);
    }

    // VALIDATE ID

    private void validateId(Long id, String name) {

        if (id == null || id <= 0) {
            throw badRequest("Valid " + name + " is required");
        }
    }

    // VALIDATE CUSTOMER AND VEHICLE

    private Vehicle validateVehicle(
            Long customerId,
            Long vehicleId) {

        validateId(customerId, "customer ID");
        validateId(vehicleId, "vehicle ID");

        Vehicle vehicle =
                vehicleService.getVehicleEntityById(vehicleId);

        if (vehicle == null) {
            throw notFound("Vehicle not found");
        }

        if (vehicle.getStatus() != VehicleStatus.ACTIVE) {
            throw conflict("Vehicle is inactive");
        }

        if (vehicle.getCustomer() == null ||
                !customerId.equals(
                        vehicle.getCustomer().getId())) {

            throw badRequest(
                    "Vehicle does not belong to the selected customer"
            );
        }

        if (vehicle.getCustomer().getStatus()
                != CustomerStatus.ACTIVE) {

            throw conflict("Customer is inactive");
        }

        if (vehicle.getVehicleType() == null ||
                vehicle.getVehicleType().isBlank()) {

            throw conflict("Vehicle type is not configured");
        }

        return vehicle;
    }

    // VALIDATE EXPIRY DATE

    private void validateValidUntil(LocalDate validUntil) {

        if (validUntil == null ||
                validUntil.isBefore(today())) {

            throw badRequest(
                    "Quotation validity date cannot be in the past"
            );
        }
    }

    // VALIDATE NOTES

    private String validateNotes(String notes) {

        if (notes == null) {
            return null;
        }

        String result = notes.trim();

        if (result.length() > 5000) {

            throw badRequest(
                    "Notes cannot exceed 5000 characters"
            );
        }

        return result;
    }

    // VALIDATE QUANTITY

    private BigDecimal validateQuantity(BigDecimal quantity) {

        if (quantity == null ||
                quantity.signum() <= 0 ||
                quantity.stripTrailingZeros().scale() > 3 ||
                quantity.compareTo(MAX_QUANTITY) > 0) {

            throw badRequest("Invalid item quantity");
        }

        return quantity.setScale(
                3,
                RoundingMode.UNNECESSARY
        );
    }

    // VALIDATE PRICE

    private BigDecimal validatePrice(
            BigDecimal price,
            boolean allowZero) {

        if (price == null ||
                price.signum() < 0 ||
                (!allowZero && price.signum() == 0) ||
                price.stripTrailingZeros().scale() > 2 ||
                price.compareTo(MAX_AMOUNT) > 0) {

            throw conflict("Invalid catalogue price");
        }

        return price.setScale(
                2,
                RoundingMode.UNNECESSARY
        );
    }

    // VALIDATE CALCULATED AMOUNT

    private BigDecimal validateAmount(BigDecimal amount) {

        if (amount == null ||
                amount.signum() < 0 ||
                amount.compareTo(MAX_AMOUNT) > 0) {

            throw badRequest(
                    "Quotation amount exceeds supported range"
            );
        }

        return amount.setScale(
                2,
                RoundingMode.HALF_UP
        );
    }

    // FIND QUOTATION

    private ServiceQuotation findQuotation(Long id) {

        validateId(id, "quotation ID");

        return quotationRepository.findById(id)
                .orElseThrow(() ->
                        notFound("Quotation not found"));
    }

    // FIND AND LOCK QUOTATION

    private ServiceQuotation findLockedQuotation(Long id) {

        validateId(id, "quotation ID");

        return quotationRepository.findLockedById(id)
                .orElseThrow(() ->
                        notFound("Quotation not found"));
    }

    // VALIDATE DRAFT

    private void validateDraft(ServiceQuotation quotation) {

        if (quotation.getStatus() != QuotationStatus.DRAFT) {

            throw conflict(
                    "Only draft quotations can be modified"
            );
        }
    }

    // CREATE SERVICE LINE

    private ServiceQuotationItem createServiceLine(
            ServiceQuotation quotation,
            ServiceQuotationItemDTO request,
            ServiceItem serviceItem,
            String vehicleType) {

        if (!Boolean.TRUE.equals(
                serviceItem.getIsActive())) {

            throw conflict("Service item is inactive");
        }

        ServiceVehiclePricingDTO pricing =
                pricingService.resolvePricing(
                        serviceItem.getId(),
                        vehicleType
                );

        if (pricing == null ||
                pricing.getPricingType() == null) {

            throw conflict("Service pricing is not configured");
        }

        ServiceQuotationItem line =
                new ServiceQuotationItem();

        line.setQuotation(quotation);
        line.setItemType(ItemType.SERVICE);
        line.setServiceItemId(serviceItem.getId());
        line.setItemCode(serviceItem.getServiceCode());
        line.setDescription(serviceItem.getName());
        line.setPricingType(pricing.getPricingType());

        BigDecimal quantity;
        BigDecimal unitPrice;

        switch (pricing.getPricingType()) {

            case FIXED -> {

                quantity = BigDecimal.ONE;

                unitPrice = validatePrice(
                        pricing.getFixedPrice(),
                        false
                );

                line.setUnit("SERVICE");
            }

            case HOURLY -> {

                quantity = request.getQuantity();

                if (quantity == null) {

                    Double hours =
                            serviceItem.getStandardLabourHours();

                    if (hours == null ||
                            !Double.isFinite(hours) ||
                            hours <= 0) {

                        throw badRequest(
                                "Valid labour hours are required"
                        );
                    }

                    quantity = BigDecimal.valueOf(hours);
                }

                quantity = validateQuantity(quantity);

                unitPrice = validatePrice(
                        pricing.getLabourRate(),
                        false
                );

                line.setUnit("HOUR");
            }

            case FREE -> {

                quantity = BigDecimal.ONE;
                unitPrice = ZERO;

                line.setUnit("SERVICE");
            }

            default -> throw conflict(
                    "Unsupported pricing type"
            );
        }

        line.setQuantity(quantity);
        line.setUnitPrice(unitPrice);

        line.setTotalAmount(
                validateAmount(
                        quantity.multiply(unitPrice)
                )
        );

        return line;
    }

    // CREATE MATERIAL LINE

    private ServiceQuotationItem createMaterialLine(
            ServiceQuotation quotation,
            StockItem stockItem,
            Long serviceItemId,
            BigDecimal quantity,
            BillingType billingType) {

        if (stockItem == null ||
                !stockItem.isActive()) {

            throw conflict(
                    "Material is not available"
            );
        }

        quantity = validateQuantity(quantity);

        if (stockItem.getUnit() == null ||
                stockItem.getUnit().isBlank()) {

            throw conflict(
                    "Stock item measurement unit is missing"
            );
        }

        if ("PCS".equalsIgnoreCase(stockItem.getUnit()) &&
                quantity.stripTrailingZeros().scale() > 0) {

            throw badRequest(
                    "PCS materials require a whole-number quantity"
            );
        }

        if (billingType == null) {
            throw conflict("Material billing type is missing");
        }

        BigDecimal unitPrice;

        if (billingType == BillingType.INCLUDED) {

            unitPrice = ZERO;

        } else {

            unitPrice = validatePrice(
                    stockItem.getSellingPrice(),
                    false
            );
        }

        ServiceQuotationItem line =
                new ServiceQuotationItem();

        line.setQuotation(quotation);
        line.setItemType(ItemType.MATERIAL);
        line.setServiceItemId(serviceItemId);
        line.setStockItemId(stockItem.getId());

        line.setItemCode(stockItem.getItemCode());
        line.setDescription(stockItem.getItemName());
        line.setUnit(stockItem.getUnit());
        line.setQuantity(quantity);
        line.setUnitPrice(unitPrice);
        line.setBillingType(billingType);

        line.setTotalAmount(
                validateAmount(
                        quantity.multiply(unitPrice)
                )
        );

        return line;
    }

    // BUILD QUOTATION ITEMS

    private List<ServiceQuotationItem> buildItems(
            ServiceQuotation quotation,
            List<ServiceQuotationItemDTO> requests,
            String vehicleType) {

        if (requests == null ||
                requests.isEmpty() ||
                requests.size() > 100) {

            throw badRequest(
                    "Quotation must contain 1 to 100 requested items"
            );
        }

        List<ServiceQuotationItem> lines =
                new ArrayList<>();

        Set<Long> selectedServices = new HashSet<>();
        Set<Long> plannedStockItems = new HashSet<>();
        Set<Long> standaloneStockItems = new HashSet<>();

        // PROCESS SERVICE ITEMS FIRST

        for (ServiceQuotationItemDTO request : requests) {

            if (request == null ||
                    request.getItemType() == null) {

                throw badRequest("Quotation item type is required");
            }

            if (request.getItemType() != ItemType.SERVICE) {
                continue;
            }

            validateId(
                    request.getServiceItemId(),
                    "service item ID"
            );

            if (request.getStockItemId() != null) {

                throw badRequest(
                        "A service line cannot contain a stock item ID"
                );
            }

            if (!selectedServices.add(
                    request.getServiceItemId())) {

                throw badRequest(
                        "Duplicate service item"
                );
            }

            ServiceItem serviceItem =
                    serviceItemRepository.findById(
                            request.getServiceItemId()
                    ).orElseThrow(() ->
                            notFound("Service item not found"));

            lines.add(
                    createServiceLine(
                            quotation,
                            request,
                            serviceItem,
                            vehicleType
                    )
            );

            // AUTOMATIC MATERIAL REQUIREMENTS

            List<ServiceMaterial> materials =
                    materialRepository.findByServiceItemId(
                            serviceItem.getId()
                    );

            for (ServiceMaterial material : materials) {

                StockItem stockItem =
                        material.getStockItem();

                if (stockItem == null) {

                    throw conflict(
                            "Service material configuration is invalid"
                    );
                }

                plannedStockItems.add(stockItem.getId());

                lines.add(
                        createMaterialLine(
                                quotation,
                                stockItem,
                                serviceItem.getId(),
                                material.getRequiredQuantity(),
                                material.getBillingType()
                        )
                );
            }
        }

        // PROCESS ADDITIONAL MATERIALS

        for (ServiceQuotationItemDTO request : requests) {

            if (request.getItemType() != ItemType.MATERIAL) {
                continue;
            }

            validateId(
                    request.getStockItemId(),
                    "stock item ID"
            );

            if (request.getServiceItemId() != null) {

                throw badRequest(
                        "Linked service materials are calculated automatically"
                );
            }

            if (plannedStockItems.contains(
                    request.getStockItemId())) {

                throw badRequest(
                        "Material is already included in the service requirements"
                );
            }

            if (!standaloneStockItems.add(
                    request.getStockItemId())) {

                throw badRequest(
                        "Duplicate standalone material"
                );
            }

            StockItem stockItem =
                    stockItemRepository.findById(
                            request.getStockItemId()
                    ).orElseThrow(() ->
                            notFound("Stock item not found"));

            lines.add(
                    createMaterialLine(
                            quotation,
                            stockItem,
                            null,
                            request.getQuantity(),
                            BillingType.SEPARATE
                    )
            );
        }

        if (lines.isEmpty() || lines.size() > 500) {

            throw badRequest(
                    "Invalid number of calculated quotation items"
            );
        }

        return lines;
    }

    // CALCULATE QUOTATION TOTALS

    private void calculateTotals(
            ServiceQuotation quotation,
            List<ServiceQuotationItem> items) {

        BigDecimal serviceTotal = ZERO;
        BigDecimal materialsTotal = ZERO;

        for (ServiceQuotationItem item : items) {

            if (item.getItemType() == ItemType.SERVICE) {

                serviceTotal = serviceTotal.add(
                        item.getTotalAmount()
                );

            } else {

                materialsTotal = materialsTotal.add(
                        item.getTotalAmount()
                );
            }
        }

        quotation.setServiceTotal(
                validateAmount(serviceTotal)
        );

        quotation.setMaterialsTotal(
                validateAmount(materialsTotal)
        );

        quotation.setTotalAmount(
                validateAmount(
                        serviceTotal.add(materialsTotal)
                )
        );
    }

    // ITEM ENTITY TO DTO

    private ServiceQuotationItemDTO convertItemToDTO(
            ServiceQuotationItem item) {

        ServiceQuotationItemDTO dto =
                new ServiceQuotationItemDTO();

        dto.setId(item.getId());

        dto.setQuotationId(
                item.getQuotation().getId()
        );

        dto.setItemType(item.getItemType());
        dto.setServiceItemId(item.getServiceItemId());
        dto.setStockItemId(item.getStockItemId());

        dto.setItemCode(item.getItemCode());
        dto.setDescription(item.getDescription());
        dto.setUnit(item.getUnit());

        dto.setQuantity(item.getQuantity());
        dto.setUnitPrice(item.getUnitPrice());
        dto.setTotalAmount(item.getTotalAmount());

        dto.setPricingType(item.getPricingType());
        dto.setBillingType(item.getBillingType());

        return dto;
    }

    // QUOTATION ENTITY TO DTO

    private ServiceQuotationDTO convertToDTO(
            ServiceQuotation quotation,
            List<ServiceQuotationItem> items) {

        ServiceQuotationDTO dto =
                new ServiceQuotationDTO();

        dto.setId(quotation.getId());
        dto.setQuotationNo(quotation.getQuotationNo());

        dto.setCustomerId(quotation.getCustomerId());
        dto.setVehicleId(quotation.getVehicleId());
        dto.setServiceJobId(quotation.getServiceJobId());

        dto.setServiceTotal(quotation.getServiceTotal());
        dto.setMaterialsTotal(quotation.getMaterialsTotal());
        dto.setTotalAmount(quotation.getTotalAmount());

        dto.setStatus(quotation.getStatus());
        dto.setValidUntil(quotation.getValidUntil());
        dto.setNotes(quotation.getNotes());

        dto.setCreatedAt(quotation.getCreatedAt());
        dto.setUpdatedAt(quotation.getUpdatedAt());

        dto.setItems(
                items.stream()
                        .map(this::convertItemToDTO)
                        .toList()
        );

        return dto;
    }

    private ServiceQuotationDTO convertToDTO(
            ServiceQuotation quotation) {

        return convertToDTO(
                quotation,
                quotationItemRepository
                        .findByQuotationIdOrderByIdAsc(
                                quotation.getId()
                        )
        );
    }

    // CREATE QUOTATION

    @Override
    public ServiceQuotationDTO createQuotation(
            ServiceQuotationDTO dto) {

        if (dto == null) {

            throw badRequest(
                    "Quotation details are required"
            );
        }

        if (dto.getId() != null ||
                dto.getServiceJobId() != null) {

            throw badRequest(
                    "New quotation cannot contain an existing ID or job link"
            );
        }

        Vehicle vehicle = validateVehicle(
                dto.getCustomerId(),
                dto.getVehicleId()
        );

        validateValidUntil(dto.getValidUntil());

        ServiceQuotation quotation =
                new ServiceQuotation();

        quotation.setQuotationNo(
                generateQuotationNo()
        );

        quotation.setCustomerId(dto.getCustomerId());
        quotation.setVehicleId(dto.getVehicleId());

        quotation.setStatus(QuotationStatus.DRAFT);
        quotation.setValidUntil(dto.getValidUntil());

        quotation.setNotes(
                validateNotes(dto.getNotes())
        );

        List<ServiceQuotationItem> items =
                buildItems(
                        quotation,
                        dto.getItems(),
                        vehicle.getVehicleType()
                );

        calculateTotals(quotation, items);

        ServiceQuotation savedQuotation =
                quotationRepository.save(quotation);

        for (ServiceQuotationItem item : items) {

            item.setQuotation(savedQuotation);
        }

        List<ServiceQuotationItem> savedItems =
                quotationItemRepository.saveAll(items);

        return convertToDTO(
                savedQuotation,
                savedItems
        );
    }

    // GET QUOTATION BY ID

    @Override
    @Transactional(readOnly = true)
    public ServiceQuotationDTO getQuotationById(
            Long id) {

        return convertToDTO(
                findQuotation(id)
        );
    }

    // GET QUOTATION BY NUMBER

    @Override
    @Transactional(readOnly = true)
    public ServiceQuotationDTO getQuotationByNo(
            String quotationNo) {

        if (quotationNo == null ||
                quotationNo.isBlank()) {

            throw badRequest(
                    "Quotation number is required"
            );
        }

        ServiceQuotation quotation =
                quotationRepository.findByQuotationNo(
                        quotationNo.trim()
                                .toUpperCase(Locale.ROOT)
                ).orElseThrow(() ->
                        notFound("Quotation not found"));

        return convertToDTO(quotation);
    }

    // UPDATE DRAFT QUOTATION

    @Override
    public ServiceQuotationDTO updateQuotation(
            Long id,
            ServiceQuotationDTO dto) {

        if (dto == null) {

            throw badRequest(
                    "Quotation details are required"
            );
        }

        ServiceQuotation quotation =
                findLockedQuotation(id);

        validateDraft(quotation);

        if (dto.getId() != null &&
                !id.equals(dto.getId())) {

            throw badRequest("Quotation ID mismatch");
        }

        if (dto.getCustomerId() != null &&
                !quotation.getCustomerId().equals(
                        dto.getCustomerId())) {

            throw badRequest(
                    "Quotation customer cannot be changed"
            );
        }

        if (dto.getVehicleId() != null &&
                !quotation.getVehicleId().equals(
                        dto.getVehicleId())) {

            throw badRequest(
                    "Quotation vehicle cannot be changed"
            );
        }

        if (dto.getServiceJobId() != null) {

            throw badRequest(
                    "Job linking is not supported by quotation update"
            );
        }

        Vehicle vehicle = validateVehicle(
                quotation.getCustomerId(),
                quotation.getVehicleId()
        );

        if (dto.getValidUntil() != null) {

            validateValidUntil(dto.getValidUntil());

            quotation.setValidUntil(
                    dto.getValidUntil()
            );
        }

        if (dto.getNotes() != null) {

            quotation.setNotes(
                    validateNotes(dto.getNotes())
            );
        }

        // IF NO ITEMS ARE PROVIDED, PRESERVE EXISTING PRICES

        if (dto.getItems() == null) {

            return convertToDTO(
                    quotationRepository.saveAndFlush(quotation)
            );
        }

        List<ServiceQuotationItem> newItems =
                buildItems(
                        quotation,
                        dto.getItems(),
                        vehicle.getVehicleType()
                );

        calculateTotals(
                quotation,
                newItems
        );

        // REPLACE DRAFT ITEMS

        quotationItemRepository.deleteByQuotationId(id);
        quotationItemRepository.flush();

        List<ServiceQuotationItem> savedItems =
                quotationItemRepository.saveAll(newItems);

        ServiceQuotation savedQuotation =
                quotationRepository.saveAndFlush(quotation);

        return convertToDTO(
                savedQuotation,
                savedItems
        );
    }

    // ISSUE QUOTATION

    @Override
    public ServiceQuotationDTO issueQuotation(
            Long id) {

        ServiceQuotation quotation =
                findLockedQuotation(id);

        validateDraft(quotation);

        if (quotation.getValidUntil() == null ||
                quotation.getValidUntil().isBefore(today())) {

            throw conflict(
                    "Expired quotation cannot be issued"
            );
        }

        validateVehicle(
                quotation.getCustomerId(),
                quotation.getVehicleId()
        );

        List<ServiceQuotationItem> items =
                quotationItemRepository
                        .findByQuotationIdOrderByIdAsc(id);

        if (items.isEmpty()) {

            throw conflict(
                    "Quotation has no items"
            );
        }

        quotation.setStatus(
                QuotationStatus.ISSUED
        );

        ServiceQuotation saved =
                quotationRepository.saveAndFlush(quotation);

        return convertToDTO(
                saved,
                items
        );
    }

    // CANCEL QUOTATION

    @Override
    public ServiceQuotationDTO cancelQuotation(
            Long id) {

        ServiceQuotation quotation =
                findLockedQuotation(id);

        if (quotation.getStatus()
                == QuotationStatus.CANCELLED) {

            return convertToDTO(quotation);
        }

        if (quotation.getStatus() != QuotationStatus.DRAFT &&
                quotation.getStatus() != QuotationStatus.ISSUED) {

            throw conflict(
                    "Quotation cannot be cancelled in its current status"
            );
        }

        quotation.setStatus(
                QuotationStatus.CANCELLED
        );

        return convertToDTO(
                quotationRepository.saveAndFlush(quotation)
        );
    }

    // SEARCH QUOTATION HISTORY

    @Override
    @Transactional(readOnly = true)
    public Page<ServiceQuotationDTO> searchQuotations(
            String quotationNo,
            Long customerId,
            Long vehicleId,
            QuotationStatus status,
            LocalDate fromDate,
            LocalDate toDate,
            Pageable pageable) {

        if (pageable == null ||
                pageable.isUnpaged() ||
                pageable.getPageSize() > 100) {

            throw badRequest(
                    "Valid pagination is required"
            );
        }

        if (customerId != null) {
            validateId(customerId, "customer ID");
        }

        if (vehicleId != null) {
            validateId(vehicleId, "vehicle ID");
        }

        if (fromDate != null &&
                toDate != null &&
                fromDate.isAfter(toDate)) {

            throw badRequest("Invalid date range");
        }

        if (LocalDate.MAX.equals(toDate)) {
            throw badRequest("Invalid end date");
        }

        Specification<ServiceQuotation> specification =
                (root, query, cb) -> {

                    List<Predicate> predicates =
                            new ArrayList<>();

                    if (quotationNo != null &&
                            !quotationNo.isBlank()) {

                        predicates.add(
                                cb.equal(
                                        cb.upper(
                                                root.get("quotationNo")
                                        ),
                                        quotationNo.trim()
                                                .toUpperCase(Locale.ROOT)
                                )
                        );
                    }

                    if (customerId != null) {

                        predicates.add(
                                cb.equal(
                                        root.get("customerId"),
                                        customerId
                                )
                        );
                    }

                    if (vehicleId != null) {

                        predicates.add(
                                cb.equal(
                                        root.get("vehicleId"),
                                        vehicleId
                                )
                        );
                    }

                    if (status != null) {

                        predicates.add(
                                cb.equal(
                                        root.get("status"),
                                        status
                                )
                        );
                    }

                    if (fromDate != null) {

                        predicates.add(
                                cb.greaterThanOrEqualTo(
                                        root.<LocalDateTime>get("createdAt"),
                                        fromDate.atStartOfDay()
                                )
                        );
                    }

                    if (toDate != null) {

                        predicates.add(
                                cb.lessThan(
                                        root.<LocalDateTime>get("createdAt"),
                                        toDate.plusDays(1)
                                                .atStartOfDay()
                                )
                        );
                    }

                    return cb.and(
                            predicates.toArray(new Predicate[0])
                    );
                };

        return quotationRepository
                .findAll(specification, pageable)
                .map(this::convertToDTO);
    }
}