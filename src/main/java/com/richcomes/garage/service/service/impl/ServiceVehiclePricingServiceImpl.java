package com.richcomes.garage.service.service.impl;

import com.richcomes.garage.service.dto.ServiceVehiclePricingDTO;
import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.entity.ServiceItem.PricingType;
import com.richcomes.garage.service.entity.ServiceVehiclePricing;
import com.richcomes.garage.service.repository.ServiceItemRepository;
import com.richcomes.garage.service.repository.ServiceVehiclePricingRepository;
import com.richcomes.garage.service.service.ServiceVehiclePricingService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

@Service
@Transactional
public class ServiceVehiclePricingServiceImpl
        implements ServiceVehiclePricingService {

    private final ServiceVehiclePricingRepository repository;
    private final ServiceItemRepository serviceItemRepository;

    @Autowired
    public ServiceVehiclePricingServiceImpl(
            ServiceVehiclePricingRepository repository,
            ServiceItemRepository serviceItemRepository) {

        this.repository = repository;
        this.serviceItemRepository = serviceItemRepository;
    }

    // =====================================================
    // VALIDATE ID
    // =====================================================

    private void validateId(Long id) {

        if (id == null || id <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid ID is required"
            );
        }
    }

    // =====================================================
    // NORMALIZE VEHICLE TYPE
    // =====================================================

    private String normalizeVehicleType(String vehicleType) {

        if (vehicleType == null || vehicleType.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Vehicle type is required"
            );
        }

        String normalized = vehicleType.trim()
                .toUpperCase(Locale.ROOT);

        if (!normalized.matches("[A-Z0-9][A-Z0-9 _-]{0,49}")) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid vehicle type"
            );
        }

        return normalized;
    }

    // =====================================================
    // VALIDATE PRICE
    // =====================================================

    private void validatePrice(BigDecimal price) {

        if (price == null ||
                price.signum() <= 0 ||
                price.stripTrailingZeros().scale() > 2 ||
                price.compareTo(
                        new BigDecimal("99999999999999999.99")
                ) > 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid positive price is required"
            );
        }
    }

    // =====================================================
    // FIND SERVICE ITEM
    // =====================================================

    private ServiceItem findServiceItem(Long id) {

        validateId(id);

        return serviceItemRepository.findById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Service item not found"
                        )
                );
    }

    private void validateActiveService(ServiceItem item) {

        if (!Boolean.TRUE.equals(item.getIsActive())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Service item is inactive"
            );
        }

        if (item.getPricingType() == null) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Service pricing is not configured"
            );
        }
    }

    // =====================================================
    // APPLY VEHICLE PRICING
    // =====================================================

    private void applyPricing(
            ServiceVehiclePricing entity,
            BigDecimal fixedPrice,
            BigDecimal labourRate) {

        PricingType pricingType =
                entity.getServiceItem().getPricingType();

        switch (pricingType) {

            case FIXED -> {

                validatePrice(fixedPrice);

                if (labourRate != null) {

                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Fixed services cannot have an hourly rate"
                    );
                }

                entity.setFixedPrice(fixedPrice);
                entity.setLabourRate(null);
            }

            case HOURLY -> {

                validatePrice(labourRate);

                if (fixedPrice != null) {

                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Hourly services cannot have a fixed price"
                    );
                }

                entity.setFixedPrice(null);
                entity.setLabourRate(labourRate);
            }

            case FREE -> {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Free services do not require vehicle-specific pricing"
                );
            }
        }
    }

    // =====================================================
    // ENTITY TO DTO
    // =====================================================

    private ServiceVehiclePricingDTO convertToDTO(
            ServiceVehiclePricing entity) {

        ServiceItem item = entity.getServiceItem();

        ServiceVehiclePricingDTO dto =
                new ServiceVehiclePricingDTO();

        dto.setId(entity.getId());
        dto.setServiceItemId(item.getId());
        dto.setServiceCode(item.getServiceCode());
        dto.setServiceName(item.getName());

        dto.setVehicleType(entity.getVehicleType());
        dto.setPricingType(item.getPricingType());

        dto.setFixedPrice(entity.getFixedPrice());
        dto.setLabourRate(entity.getLabourRate());

        dto.setIsActive(entity.getIsActive());

        return dto;
    }

    // =====================================================
    // FIND VEHICLE PRICING
    // =====================================================

    private ServiceVehiclePricing findPricing(Long id) {

        validateId(id);

        return repository.findById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Vehicle pricing not found"
                        )
                );
    }

    // =====================================================
    // CREATE VEHICLE PRICING
    // =====================================================

    @Override
    public ServiceVehiclePricingDTO createPricing(
            ServiceVehiclePricingDTO dto) {

        if (dto == null || dto.getId() != null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid pricing request"
            );
        }

        ServiceItem serviceItem =
                findServiceItem(dto.getServiceItemId());

        validateActiveService(serviceItem);

        String vehicleType = normalizeVehicleType(
                dto.getVehicleType()
        );

        if (repository.existsByServiceItemIdAndVehicleType(
                serviceItem.getId(),
                vehicleType)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Pricing already exists for this vehicle type"
            );
        }

        ServiceVehiclePricing entity =
                new ServiceVehiclePricing();

        entity.setServiceItem(serviceItem);
        entity.setVehicleType(vehicleType);

        entity.setIsActive(
                dto.getIsActive() == null ||
                        dto.getIsActive()
        );

        applyPricing(
                entity,
                dto.getFixedPrice(),
                dto.getLabourRate()
        );

        return convertToDTO(repository.save(entity));
    }

    // =====================================================
    // GET PRICING BY SERVICE ITEM
    // =====================================================

    @Override
    @Transactional(readOnly = true)
    public List<ServiceVehiclePricingDTO>
    getPricingByServiceItemId(Long serviceItemId) {

        findServiceItem(serviceItemId);

        return repository
                .findByServiceItemId(serviceItemId)
                .stream()
                .map(this::convertToDTO)
                .toList();
    }

    // =====================================================
    // GET PRICING BY ID
    // =====================================================

    @Override
    @Transactional(readOnly = true)
    public ServiceVehiclePricingDTO getPricingById(Long id) {

        return convertToDTO(findPricing(id));
    }

    // =====================================================
    // UPDATE VEHICLE PRICING
    // =====================================================

    @Override
    public ServiceVehiclePricingDTO updatePricing(
            Long id,
            ServiceVehiclePricingDTO dto) {

        if (dto == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Pricing details are required"
            );
        }

        ServiceVehiclePricing existing =
                findPricing(id);

        ServiceItem item = existing.getServiceItem();

        validateActiveService(item);

        if (dto.getServiceItemId() != null &&
                !dto.getServiceItemId().equals(item.getId())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Service item association cannot be changed"
            );
        }

        if (dto.getVehicleType() != null) {

            String vehicleType = normalizeVehicleType(
                    dto.getVehicleType()
            );

            if (repository
                    .existsByServiceItemIdAndVehicleTypeAndIdNot(
                            item.getId(),
                            vehicleType,
                            id)) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Pricing already exists for this vehicle type"
                );
            }

            existing.setVehicleType(vehicleType);
        }

        BigDecimal fixedPrice =
                dto.getFixedPrice() != null
                        ? dto.getFixedPrice()
                        : existing.getFixedPrice();

        BigDecimal labourRate =
                dto.getLabourRate() != null
                        ? dto.getLabourRate()
                        : existing.getLabourRate();

        // Clear obsolete pricing fields if pricing mode changed
        if (item.getPricingType() == PricingType.FIXED &&
                dto.getLabourRate() == null) {

            labourRate = null;
        }

        if (item.getPricingType() == PricingType.HOURLY &&
                dto.getFixedPrice() == null) {

            fixedPrice = null;
        }

        applyPricing(existing, fixedPrice, labourRate);

        if (dto.getIsActive() != null) {

            existing.setIsActive(dto.getIsActive());
        }

        return convertToDTO(repository.save(existing));
    }

    // =====================================================
    // DEACTIVATE VEHICLE PRICING
    // =====================================================

    @Override
    public void deactivatePricing(Long id) {

        ServiceVehiclePricing entity = findPricing(id);

        entity.setIsActive(false);

        repository.save(entity);
    }

    // =====================================================
    // RESOLVE SERVICE PRICE
    // =====================================================

    @Override
    @Transactional(readOnly = true)
    public ServiceVehiclePricingDTO resolvePricing(
            Long serviceItemId,
            String vehicleType) {

        ServiceItem item = findServiceItem(serviceItemId);

        validateActiveService(item);

        String normalizedType =
                normalizeVehicleType(vehicleType);

        // Free service always remains free
        if (item.getPricingType() == PricingType.FREE) {

            return createDefaultPricingDTO(
                    item,
                    normalizedType
            );
        }

        var customPricing = repository
                .findByServiceItemIdAndVehicleTypeAndIsActiveTrue(
                        serviceItemId,
                        normalizedType
                );

        if (customPricing.isPresent()) {

            ServiceVehiclePricing pricing =
                    customPricing.get();

            // Reject incompatible or outdated pricing
            if (item.getPricingType() == PricingType.FIXED) {

                validatePrice(pricing.getFixedPrice());

                if (pricing.getLabourRate() != null) {

                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Vehicle pricing requires reconfiguration"
                    );
                }

            } else if (item.getPricingType() == PricingType.HOURLY) {

                validatePrice(pricing.getLabourRate());

                if (pricing.getFixedPrice() != null) {

                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Vehicle pricing requires reconfiguration"
                    );
                }
            }

            return convertToDTO(pricing);
        }

        // Use default catalogue price
        return createDefaultPricingDTO(
                item,
                normalizedType
        );
    }

    // =====================================================
    // DEFAULT CATALOGUE PRICING
    // =====================================================

    private ServiceVehiclePricingDTO createDefaultPricingDTO(
            ServiceItem item,
            String vehicleType) {

        ServiceVehiclePricingDTO dto =
                new ServiceVehiclePricingDTO();

        dto.setServiceItemId(item.getId());
        dto.setServiceCode(item.getServiceCode());
        dto.setServiceName(item.getName());

        dto.setVehicleType(vehicleType);
        dto.setPricingType(item.getPricingType());
        dto.setIsActive(true);

        switch (item.getPricingType()) {

            case FIXED -> {

                validatePrice(item.getFixedPrice());

                dto.setFixedPrice(item.getFixedPrice());
                dto.setLabourRate(null);
            }

            case HOURLY -> {

                validatePrice(item.getDefaultLabourRate());

                dto.setFixedPrice(null);

                dto.setLabourRate(
                        item.getDefaultLabourRate()
                );
            }

            case FREE -> {

                dto.setFixedPrice(BigDecimal.ZERO);
                dto.setLabourRate(BigDecimal.ZERO);
            }
        }

        return dto;
    }
}