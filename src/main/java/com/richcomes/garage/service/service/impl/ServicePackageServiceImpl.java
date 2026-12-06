package com.richcomes.garage.service.service.impl;

import com.richcomes.garage.service.dto.AddPackageToJobRequest;
import com.richcomes.garage.service.dto.AddPackageToJobResponse;
import com.richcomes.garage.service.dto.ServiceJobItemDTO;
import com.richcomes.garage.service.dto.ServicePackageDTO;
import com.richcomes.garage.service.dto.ServicePackageItemDTO;
import com.richcomes.garage.service.dto.ServiceVehiclePricingDTO;

import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.entity.ServiceJob;
import com.richcomes.garage.service.entity.ServicePackage;
import com.richcomes.garage.service.entity.ServicePackageItem;

import com.richcomes.garage.service.repository.ServiceItemRepository;
import com.richcomes.garage.service.repository.ServiceJobRepository;
import com.richcomes.garage.service.repository.ServicePackageRepository;
import com.richcomes.garage.service.repository.ServicePackageItemRepository;

import com.richcomes.garage.service.service.ServiceJobItemService;
import com.richcomes.garage.service.service.ServicePackageService;
import com.richcomes.garage.service.service.ServiceVehiclePricingService;

import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.service.VehicleService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Service
@Transactional
public class ServicePackageServiceImpl
        implements ServicePackageService {

    private final ServicePackageRepository repository;
    private final ServicePackageItemRepository packageItemRepository;
    private final ServiceItemRepository serviceItemRepository;
    private final ServiceJobRepository jobRepository;
    private final ServiceJobItemService jobItemService;
    private final VehicleService vehicleService;
    private final ServiceVehiclePricingService vehiclePricingService;

    @Autowired
    public ServicePackageServiceImpl(
            ServicePackageRepository repository,
            ServicePackageItemRepository packageItemRepository,
            ServiceItemRepository serviceItemRepository,
            ServiceJobRepository jobRepository,
            ServiceJobItemService jobItemService,
            VehicleService vehicleService,
            ServiceVehiclePricingService vehiclePricingService) {

        this.repository = repository;
        this.packageItemRepository = packageItemRepository;
        this.serviceItemRepository = serviceItemRepository;
        this.jobRepository = jobRepository;
        this.jobItemService = jobItemService;
        this.vehicleService = vehicleService;
        this.vehiclePricingService = vehiclePricingService;
    }

    // =====================================================
    // VALIDATE PACKAGE CODE
    // =====================================================

    private String normalizePackageCode(String code) {

        if (code == null || code.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Package code is required"
            );
        }

        String normalized = code.trim()
                .toUpperCase(Locale.ROOT);

        if (!normalized.matches("[A-Z0-9-]{1,50}")) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid package code"
            );
        }

        return normalized;
    }

    // =====================================================
    // VALIDATE PACKAGE NAME
    // =====================================================

    private String validateName(String name) {

        if (name == null ||
                name.isBlank() ||
                name.trim().length() > 150) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid package name is required"
            );
        }

        return name.trim();
    }

    // =====================================================
    // CALCULATE DEFAULT SERVICE PRICE
    // =====================================================

    private BigDecimal calculateServicePrice(ServiceItem item) {

        if (item.getPricingType() == null) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Service pricing is not configured"
            );
        }

        BigDecimal amount;

        switch (item.getPricingType()) {

            case FIXED -> {

                if (item.getFixedPrice() == null ||
                        item.getFixedPrice().signum() <= 0) {

                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Invalid fixed price"
                    );
                }

                amount = item.getFixedPrice();
            }

            case HOURLY -> {

                Double hours = item.getStandardLabourHours();
                BigDecimal rate = item.getDefaultLabourRate();

                if (hours == null ||
                        !Double.isFinite(hours) ||
                        hours <= 0 ||
                        rate == null ||
                        rate.signum() <= 0) {

                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Invalid hourly service pricing"
                    );
                }

                amount = BigDecimal.valueOf(hours)
                        .multiply(rate);
            }

            case FREE -> amount = BigDecimal.ZERO;

            default -> throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Unsupported pricing type"
            );
        }

        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    // =====================================================
    // CALCULATE VEHICLE-SPECIFIC SERVICE PRICE
    // =====================================================

    private BigDecimal calculateVehicleServicePrice(
            ServiceItem item,
            ServiceVehiclePricingDTO pricing) {

        if (pricing == null ||
                item.getPricingType() == null ||
                item.getPricingType() != pricing.getPricingType()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid vehicle pricing configuration"
            );
        }

        BigDecimal amount;

        switch (item.getPricingType()) {

            case FIXED -> {

                if (pricing.getFixedPrice() == null ||
                        pricing.getFixedPrice().signum() <= 0) {

                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Invalid vehicle-specific fixed price"
                    );
                }

                amount = pricing.getFixedPrice();
            }

            case HOURLY -> {

                Double hours = item.getStandardLabourHours();
                BigDecimal rate = pricing.getLabourRate();

                if (hours == null ||
                        !Double.isFinite(hours) ||
                        hours <= 0 ||
                        rate == null ||
                        rate.signum() <= 0) {

                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Invalid hourly pricing configuration"
                    );
                }

                amount = BigDecimal.valueOf(hours)
                        .multiply(rate);
            }

            case FREE -> amount = BigDecimal.ZERO;

            default -> throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Unsupported pricing type"
            );
        }

        amount = amount.setScale(
                2,
                RoundingMode.HALF_UP
        );

        if (amount.compareTo(
                new BigDecimal("99999999999999999.99")
        ) > 0) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Calculated price exceeds supported range"
            );
        }

        return amount;
    }

    // =====================================================
    // FIND PACKAGE
    // =====================================================

    private ServicePackage findPackage(Long id) {

        if (id == null || id <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid package ID"
            );
        }

        return repository.findById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Service package not found"
                        )
                );
    }

    // =====================================================
    // PACKAGE ITEM ENTITY TO DTO
    // =====================================================

    private ServicePackageItemDTO convertItemToDTO(
            ServicePackageItem entity) {

        ServiceItem serviceItem = entity.getServiceItem();

        ServicePackageItemDTO dto =
                new ServicePackageItemDTO();

        dto.setId(entity.getId());

        dto.setServicePackageId(
                entity.getServicePackage().getId()
        );

        dto.setServiceItemId(serviceItem.getId());
        dto.setServiceCode(serviceItem.getServiceCode());
        dto.setServiceName(serviceItem.getName());
        dto.setPricingType(serviceItem.getPricingType());
        dto.setIsOptional(entity.getIsOptional());

        dto.setEstimatedPrice(
                calculateServicePrice(serviceItem)
        );

        return dto;
    }

    // =====================================================
    // PACKAGE ENTITY TO DTO
    // =====================================================

    private ServicePackageDTO convertToDTO(
            ServicePackage entity,
            List<ServicePackageItem> packageItems) {

        ServicePackageDTO dto = new ServicePackageDTO();

        dto.setId(entity.getId());
        dto.setPackageCode(entity.getPackageCode());
        dto.setName(entity.getName());
        dto.setDescription(entity.getDescription());
        dto.setIsCustomizable(entity.getIsCustomizable());
        dto.setIsActive(entity.getIsActive());
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());

        List<ServicePackageItemDTO> items = packageItems
                .stream()
                .map(this::convertItemToDTO)
                .toList();

        BigDecimal totalPrice = items.stream()
                .map(ServicePackageItemDTO::getEstimatedPrice)
                .reduce(
                        BigDecimal.ZERO,
                        BigDecimal::add
                );

        dto.setItems(items);

        dto.setTotalPrice(
                totalPrice.setScale(
                        2,
                        RoundingMode.HALF_UP
                )
        );

        return dto;
    }

    private ServicePackageDTO loadPackageDTO(
            ServicePackage entity) {

        List<ServicePackageItem> items =
                packageItemRepository
                        .findByServicePackageId(
                                entity.getId()
                        );

        return convertToDTO(entity, items);
    }

    // =====================================================
    // VALIDATE AND BUILD PACKAGE ITEMS
    // =====================================================

    private List<ServicePackageItem> buildPackageItems(
            ServicePackage servicePackage,
            List<ServicePackageItemDTO> requestedItems) {

        if (requestedItems == null ||
                requestedItems.isEmpty() ||
                requestedItems.size() > 100) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Package must contain 1 to 100 services"
            );
        }

        Set<Long> serviceIds = new HashSet<>();

        List<ServicePackageItem> items =
                new ArrayList<>();

        for (ServicePackageItemDTO requestedItem :
                requestedItems) {

            if (requestedItem == null ||
                    requestedItem.getServiceItemId() == null ||
                    requestedItem.getServiceItemId() <= 0) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Valid service item ID is required"
                );
            }

            Long serviceItemId =
                    requestedItem.getServiceItemId();

            if (!serviceIds.add(serviceItemId)) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Duplicate service in package"
                );
            }

            ServiceItem serviceItem =
                    serviceItemRepository
                            .findById(serviceItemId)
                            .orElseThrow(() ->
                                    new ResponseStatusException(
                                            HttpStatus.NOT_FOUND,
                                            "Service item not found"
                                    )
                            );

            if (!Boolean.TRUE.equals(
                    serviceItem.getIsActive())) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Inactive service cannot be added"
                );
            }

            boolean optional = Boolean.TRUE.equals(
                    requestedItem.getIsOptional()
            );

            if (optional && !Boolean.TRUE.equals(
                    servicePackage.getIsCustomizable())) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Only customizable packages may contain optional services"
                );
            }

            calculateServicePrice(serviceItem);

            ServicePackageItem packageItem =
                    new ServicePackageItem();

            packageItem.setServicePackage(servicePackage);
            packageItem.setServiceItem(serviceItem);
            packageItem.setIsOptional(optional);

            items.add(packageItem);
        }

        return items;
    }

    // =====================================================
    // CREATE PACKAGE
    // =====================================================

    @Override
    public ServicePackageDTO createPackage(
            ServicePackageDTO dto) {

        if (dto == null || dto.getId() != null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid package request"
            );
        }

        String code = normalizePackageCode(
                dto.getPackageCode()
        );

        if (repository.existsByPackageCode(code)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Package code already exists"
            );
        }

        ServicePackage entity = new ServicePackage();

        entity.setPackageCode(code);
        entity.setName(validateName(dto.getName()));
        entity.setDescription(dto.getDescription());

        entity.setIsCustomizable(
                Boolean.TRUE.equals(
                        dto.getIsCustomizable()
                )
        );

        entity.setIsActive(
                dto.getIsActive() == null ||
                        dto.getIsActive()
        );

        List<ServicePackageItem> items =
                buildPackageItems(
                        entity,
                        dto.getItems()
                );

        ServicePackage savedPackage =
                repository.save(entity);

        items.forEach(item ->
                item.setServicePackage(savedPackage));

        List<ServicePackageItem> savedItems =
                packageItemRepository.saveAll(items);

        return convertToDTO(savedPackage, savedItems);
    }

    // =====================================================
    // GET ALL PACKAGES
    // =====================================================

    @Override
    @Transactional(readOnly = true)
    public List<ServicePackageDTO> getAllPackages() {

        return repository.findAll()
                .stream()
                .map(this::loadPackageDTO)
                .toList();
    }

    // =====================================================
    // GET ACTIVE PACKAGES
    // =====================================================

    @Override
    @Transactional(readOnly = true)
    public List<ServicePackageDTO> getActivePackages() {

        return repository.findByIsActiveTrue()
                .stream()
                .map(this::loadPackageDTO)
                .toList();
    }

    // =====================================================
    // GET PACKAGE BY ID
    // =====================================================

    @Override
    @Transactional(readOnly = true)
    public ServicePackageDTO getPackageById(Long id) {

        return loadPackageDTO(findPackage(id));
    }

    // =====================================================
    // GET PACKAGE BY CODE
    // =====================================================

    @Override
    @Transactional(readOnly = true)
    public ServicePackageDTO getPackageByCode(
            String code) {

        ServicePackage entity =
                repository.findByPackageCode(
                                normalizePackageCode(code)
                        )
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Service package not found"
                                )
                        );

        return loadPackageDTO(entity);
    }

    // =====================================================
    // UPDATE PACKAGE
    // =====================================================

    @Override
    public ServicePackageDTO updatePackage(
            Long id,
            ServicePackageDTO dto) {

        if (id == null || id <= 0 || dto == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid package update request"
            );
        }

        ServicePackage existing = repository
                .findLockedById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Service package not found"
                        )
                );

        if (dto.getPackageCode() != null) {

            String code = normalizePackageCode(
                    dto.getPackageCode()
            );

            if (repository.existsByPackageCodeAndIdNot(
                    code, id)) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Package code already exists"
                );
            }

            existing.setPackageCode(code);
        }

        if (dto.getName() != null) {

            existing.setName(
                    validateName(dto.getName())
            );
        }

        if (dto.getDescription() != null) {

            existing.setDescription(
                    dto.getDescription()
            );
        }

        if (dto.getIsCustomizable() != null) {

            existing.setIsCustomizable(
                    dto.getIsCustomizable()
            );
        }

        if (dto.getIsActive() != null) {

            existing.setIsActive(
                    dto.getIsActive()
            );
        }

        List<ServicePackageItem> items;

        if (dto.getItems() != null) {

            items = buildPackageItems(
                    existing,
                    dto.getItems()
            );

            packageItemRepository
                    .deleteByServicePackageId(id);

            packageItemRepository.flush();

            items = packageItemRepository.saveAll(items);

        } else {

            items = packageItemRepository
                    .findByServicePackageId(id);

            boolean hasOptionalItems = items.stream()
                    .anyMatch(item ->
                            Boolean.TRUE.equals(
                                    item.getIsOptional()
                            )
                    );

            if (hasOptionalItems &&
                    !Boolean.TRUE.equals(
                            existing.getIsCustomizable())) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Non-customizable package cannot contain optional services"
                );
            }
        }

        ServicePackage saved =
                repository.saveAndFlush(existing);

        return convertToDTO(saved, items);
    }

    // =====================================================
    // DEACTIVATE PACKAGE
    // =====================================================

    @Override
    public void deactivatePackage(Long id) {

        ServicePackage entity =
                repository.findLockedById(id)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Service package not found"
                                )
                        );

        entity.setIsActive(false);

        repository.save(entity);
    }

    // =====================================================
    // CUSTOMIZE PACKAGE
    // =====================================================

    @Override
    @Transactional(readOnly = true)
    public ServicePackageDTO customizePackage(
            Long packageId,
            List<Long> excludedServiceItemIds) {

        ServicePackage entity = findPackage(packageId);

        if (!Boolean.TRUE.equals(entity.getIsActive())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Package is inactive"
            );
        }

        Set<Long> excludedIds = new HashSet<>();

        if (excludedServiceItemIds != null) {

            if (excludedServiceItemIds.size() > 100) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Too many excluded services"
                );
            }

            for (Long id : excludedServiceItemIds) {

                if (id == null || id <= 0) {

                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Invalid excluded service ID"
                    );
                }

                excludedIds.add(id);
            }
        }

        if (!excludedIds.isEmpty() &&
                !Boolean.TRUE.equals(
                        entity.getIsCustomizable())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Package is not customizable"
            );
        }

        List<ServicePackageItem> originalItems =
                packageItemRepository
                        .findByServicePackageId(packageId);

        List<ServicePackageItem> selectedItems =
                new ArrayList<>();

        Set<Long> availableServiceIds =
                new HashSet<>();

        for (ServicePackageItem item : originalItems) {

            Long serviceId =
                    item.getServiceItem().getId();

            availableServiceIds.add(serviceId);

            if (excludedIds.contains(serviceId)) {

                if (!Boolean.TRUE.equals(
                        item.getIsOptional())) {

                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Required service cannot be excluded"
                    );
                }

            } else {

                if (!Boolean.TRUE.equals(
                        item.getServiceItem().getIsActive())) {

                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Selected service is inactive"
                    );
                }

                selectedItems.add(item);
            }
        }

        if (!availableServiceIds.containsAll(excludedIds)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Excluded service does not belong to package"
            );
        }

        if (selectedItems.isEmpty()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Package must contain at least one service"
            );
        }

        return convertToDTO(entity, selectedItems);
    }

    // =====================================================
    // ADD SERVICE PACKAGE TO JOB CARD
    // =====================================================

    @Override
    @Transactional
    public AddPackageToJobResponse addPackageToJob(
            AddPackageToJobRequest request) {

        if (request == null ||
                request.getServiceJobId() == null ||
                request.getServicePackageId() == null ||
                request.getServiceJobId() <= 0 ||
                request.getServicePackageId() <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid job ID and package ID are required"
            );
        }

        Long jobId = request.getServiceJobId();
        Long packageId = request.getServicePackageId();

        ServiceJob job = jobRepository
                .findLockedById(jobId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Service job not found"
                        )
                );

        if (job.getStatus() != ServiceJob.JobStatus.PENDING &&
                job.getStatus() !=
                        ServiceJob.JobStatus.IN_PROGRESS) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Package cannot be added to this job status"
            );
        }

        repository.findLockedById(packageId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Service package not found"
                        )
                );

        ServicePackageDTO selectedPackage =
                customizePackage(
                        packageId,
                        request.getExcludedServiceItemIds()
                );

        Set<Long> existingServiceIds =
                new HashSet<>();

        for (ServiceJobItemDTO existingItem :
                jobItemService.getItemsByJobId(jobId)) {

            existingServiceIds.add(
                    existingItem.getServiceItemId()
            );
        }

        for (ServicePackageItemDTO item :
                selectedPackage.getItems()) {

            if (existingServiceIds.contains(
                    item.getServiceItemId())) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "A selected service already exists in this job"
                );
            }
        }

        List<ServiceJobItemDTO> addedItems =
                new ArrayList<>();

        BigDecimal totalAmount = BigDecimal.ZERO;

        for (ServicePackageItemDTO packageItem :
                selectedPackage.getItems()) {

            ServiceJobItemDTO jobItemDTO =
                    new ServiceJobItemDTO();

            jobItemDTO.setServiceJobId(jobId);

            jobItemDTO.setServiceItemId(
                    packageItem.getServiceItemId()
            );

            ServiceJobItemDTO savedItem =
                    jobItemService.addJobItem(jobItemDTO);

            addedItems.add(savedItem);

            totalAmount = totalAmount.add(
                    savedItem.getTotalAmount()
            );
        }

        AddPackageToJobResponse response =
                new AddPackageToJobResponse();

        response.setServiceJobId(jobId);
        response.setServicePackageId(packageId);
        response.setPackageCode(
                selectedPackage.getPackageCode()
        );
        response.setPackageName(
                selectedPackage.getName()
        );
        response.setAddedItemCount(addedItems.size());

        response.setTotalAmount(
                totalAmount.setScale(
                        2,
                        RoundingMode.HALF_UP
                )
        );

        response.setJobItems(addedItems);

        return response;
    }

    // =====================================================
    // VEHICLE-SPECIFIC PACKAGE ESTIMATE
    // =====================================================

    @Override
    @Transactional(readOnly = true)
    public ServicePackageDTO estimatePackageForVehicle(
            Long packageId,
            Long vehicleId,
            List<Long> excludedServiceItemIds) {

        if (packageId == null ||
                packageId <= 0 ||
                vehicleId == null ||
                vehicleId <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid package ID and vehicle ID are required"
            );
        }

        // Load actual vehicle
        Vehicle vehicle =
                vehicleService.getVehicleEntityById(
                        vehicleId
                );

        if (vehicle == null) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Vehicle not found"
            );
        }

        String vehicleType = vehicle.getVehicleType();

        if (vehicleType == null ||
                vehicleType.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Vehicle type is not configured"
            );
        }

        // Load and validate selected package
        ServicePackageDTO selectedPackage =
                customizePackage(
                        packageId,
                        excludedServiceItemIds
                );

        BigDecimal totalPrice = BigDecimal.ZERO;

        // Calculate each selected service price
        for (ServicePackageItemDTO packageItem :
                selectedPackage.getItems()) {

            ServiceItem serviceItem =
                    serviceItemRepository
                            .findById(
                                    packageItem.getServiceItemId()
                            )
                            .orElseThrow(() ->
                                    new ResponseStatusException(
                                            HttpStatus.NOT_FOUND,
                                            "Service item not found"
                                    )
                            );

            // Resolve vehicle-specific pricing
            ServiceVehiclePricingDTO pricing =
                    vehiclePricingService.resolvePricing(
                            serviceItem.getId(),
                            vehicleType
                    );

            BigDecimal amount =
                    calculateVehicleServicePrice(
                            serviceItem,
                            pricing
                    );

            packageItem.setEstimatedPrice(amount);

            totalPrice = totalPrice.add(amount);
        }

        // Return calculated estimate
        selectedPackage.setTotalPrice(
                totalPrice.setScale(
                        2,
                        RoundingMode.HALF_UP
                )
        );

        return selectedPackage;
    }
}