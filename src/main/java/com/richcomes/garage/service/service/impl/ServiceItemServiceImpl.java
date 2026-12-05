package com.richcomes.garage.service.service.impl;

import com.richcomes.garage.service.dto.ServiceItemDTO;
import com.richcomes.garage.service.entity.ServiceCategory;
import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.entity.ServiceItem.PricingType;
import com.richcomes.garage.service.repository.ServiceCategoryRepository;
import com.richcomes.garage.service.repository.ServiceItemRepository;
import com.richcomes.garage.service.service.ServiceItemService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

@Service
@Transactional
public class ServiceItemServiceImpl implements ServiceItemService {

    private final ServiceItemRepository repository;
    private final ServiceCategoryRepository categoryRepository;

    @Autowired
    public ServiceItemServiceImpl(
            ServiceItemRepository repository,
            ServiceCategoryRepository categoryRepository) {

        this.repository = repository;
        this.categoryRepository = categoryRepository;
    }

    // SERVICE CODE VALIDATION
    private String normalizeServiceCode(String serviceCode) {

        if (serviceCode == null || serviceCode.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Service code is required"
            );
        }

        String normalized = serviceCode.trim()
                .toUpperCase(Locale.ROOT);

        if (!normalized.matches("[A-Z0-9-]{1,50}")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid service code format"
            );
        }

        return normalized;
    }

    // VALIDATE POSITIVE PRICE
    private void validatePrice(BigDecimal price, String field) {

        if (price == null ||
                price.compareTo(BigDecimal.ZERO) <= 0 ||
                price.stripTrailingZeros().scale() > 2 ||
                price.compareTo(
                        new BigDecimal("99999999999999999.99")
                ) > 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid " + field
            );
        }
    }

    // FLEXIBLE PRICING
    private void applyPricing(
            ServiceItem entity,
            ServiceItemDTO dto) {

        PricingType pricingType = dto.getPricingType();

        if (pricingType == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Pricing type is required"
            );
        }

        switch (pricingType) {

            case FIXED -> {

                validatePrice(dto.getFixedPrice(), "fixed price");

                entity.setFixedPrice(dto.getFixedPrice());
                entity.setDefaultLabourRate(null);
                entity.setStandardLabourHours(null);
            }

            case HOURLY -> {

                validatePrice(
                        dto.getDefaultLabourRate(),
                        "labour rate"
                );

                Double hours = dto.getStandardLabourHours();

                if (hours == null ||
                        !Double.isFinite(hours) ||
                        hours <= 0) {

                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Labour hours must be greater than zero"
                    );
                }

                entity.setFixedPrice(null);
                entity.setDefaultLabourRate(
                        dto.getDefaultLabourRate()
                );
                entity.setStandardLabourHours(hours);
            }

            case FREE -> {

                if ((dto.getFixedPrice() != null &&
                        dto.getFixedPrice().signum() != 0) ||
                        (dto.getDefaultLabourRate() != null &&
                                dto.getDefaultLabourRate().signum() != 0)) {

                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Free service must not have a charge"
                    );
                }

                entity.setFixedPrice(BigDecimal.ZERO);
                entity.setDefaultLabourRate(BigDecimal.ZERO);
                entity.setStandardLabourHours(null);
            }
        }

        entity.setPricingType(pricingType);
    }

    // ENTITY TO DTO
    private ServiceItemDTO convertToDTO(ServiceItem entity) {

        ServiceItemDTO dto = new ServiceItemDTO();

        dto.setId(entity.getId());
        dto.setServiceCode(entity.getServiceCode());
        dto.setName(entity.getName());
        dto.setDescription(entity.getDescription());

        dto.setPricingType(entity.getPricingType());
        dto.setFixedPrice(entity.getFixedPrice());

        dto.setStandardLabourHours(entity.getStandardLabourHours());
        dto.setDefaultLabourRate(entity.getDefaultLabourRate());
        dto.setIsActive(entity.getIsActive());

        if (entity.getCategory() != null) {

            dto.setCategoryId(entity.getCategory().getId());
            dto.setCategoryName(entity.getCategory().getName());
        }

        return dto;
    }

    // DTO TO ENTITY
    private ServiceItem convertToEntity(ServiceItemDTO dto) {

        ServiceItem entity = new ServiceItem();

        entity.setServiceCode(
                normalizeServiceCode(dto.getServiceCode())
        );

        entity.setName(dto.getName());
        entity.setDescription(dto.getDescription());

        applyPricing(entity, dto);

        entity.setIsActive(
                dto.getIsActive() != null
                        ? dto.getIsActive()
                        : true
        );

        if (dto.getCategoryId() == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Category ID is required"
            );
        }

        ServiceCategory category = categoryRepository
                .findById(dto.getCategoryId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Category not found"
                ));

        entity.setCategory(category);

        return entity;
    }

    // CREATE SERVICE ITEM
    @Override
    public ServiceItemDTO createServiceItem(
            ServiceItemDTO serviceItemDTO) {

        String serviceCode = normalizeServiceCode(
                serviceItemDTO.getServiceCode()
        );

        if (repository.existsByServiceCode(serviceCode)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Service code already exists"
            );
        }

        ServiceItem entity = convertToEntity(serviceItemDTO);

        return convertToDTO(repository.save(entity));
    }

    // GET ALL SERVICE ITEMS
    @Override
    @Transactional(readOnly = true)
    public List<ServiceItemDTO> getAllServiceItems() {

        return repository.findAll()
                .stream()
                .map(this::convertToDTO)
                .collect(Collectors.toList());
    }

    // GET SERVICE BY ID
    @Override
    @Transactional(readOnly = true)
    public ServiceItemDTO getServiceItemById(Long id) {

        ServiceItem entity = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Service item not found"
                ));

        return convertToDTO(entity);
    }

    // GET SERVICE BY CODE
    @Override
    @Transactional(readOnly = true)
    public ServiceItemDTO getServiceItemByCode(
            String serviceCode) {

        String normalizedCode = normalizeServiceCode(serviceCode);

        ServiceItem entity = repository
                .findByServiceCode(normalizedCode)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Service code not found"
                ));

        return convertToDTO(entity);
    }

    // UPDATE SERVICE ITEM
    @Override
    public ServiceItemDTO updateServiceItem(
            Long id,
            ServiceItemDTO updatedDTO) {

        ServiceItem existing = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Service item not found"
                ));

        if (updatedDTO.getServiceCode() != null) {

            String serviceCode = normalizeServiceCode(
                    updatedDTO.getServiceCode()
            );

            if (repository.existsByServiceCodeAndIdNot(
                    serviceCode, id)) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Service code already exists"
                );
            }

            existing.setServiceCode(serviceCode);
        }

        // Update pricing only when explicitly requested
        if (updatedDTO.getPricingType() != null) {

            applyPricing(existing, updatedDTO);

        } else if (updatedDTO.getFixedPrice() != null ||
                updatedDTO.getDefaultLabourRate() != null ||
                updatedDTO.getStandardLabourHours() != null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Pricing type is required when changing prices"
            );
        }

        if (updatedDTO.getName() != null) {
            existing.setName(updatedDTO.getName());
        }

        if (updatedDTO.getDescription() != null) {
            existing.setDescription(updatedDTO.getDescription());
        }

        if (updatedDTO.getIsActive() != null) {
            existing.setIsActive(updatedDTO.getIsActive());
        }

        if (updatedDTO.getCategoryId() != null) {

            ServiceCategory category = categoryRepository
                    .findById(updatedDTO.getCategoryId())
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND,
                            "Category not found"
                    ));

            existing.setCategory(category);
        }

        return convertToDTO(repository.save(existing));
    }

    // DELETE SERVICE ITEM
    @Override
    public void deleteServiceItem(Long id) {

        repository.deleteById(id);
    }

    // GET ITEMS BY CATEGORY
    @Override
    @Transactional(readOnly = true)
    public List<ServiceItemDTO> getItemsByCategoryId(
            Long categoryId) {

        return repository.findByCategoryId(categoryId)
                .stream()
                .map(this::convertToDTO)
                .collect(Collectors.toList());
    }
}