package com.richcomes.garage.service.service.impl;

import com.richcomes.garage.inventory.stockitem.entity.StockItem;
import com.richcomes.garage.inventory.stockitem.repository.StockItemRepository;

import com.richcomes.garage.service.dto.ServiceMaterialDTO;
import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.entity.ServiceMaterial;
import com.richcomes.garage.service.repository.ServiceItemRepository;
import com.richcomes.garage.service.repository.ServiceMaterialRepository;
import com.richcomes.garage.service.service.ServiceMaterialService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

@Service
@Transactional
public class ServiceMaterialServiceImpl
        implements ServiceMaterialService {

    private final ServiceMaterialRepository repository;
    private final ServiceItemRepository serviceItemRepository;
    private final StockItemRepository stockItemRepository;

    @Autowired
    public ServiceMaterialServiceImpl(
            ServiceMaterialRepository repository,
            ServiceItemRepository serviceItemRepository,
            StockItemRepository stockItemRepository) {

        this.repository = repository;
        this.serviceItemRepository = serviceItemRepository;
        this.stockItemRepository = stockItemRepository;
    }

    // =====================================================
    // VALIDATE ID
    // =====================================================

    private void validateId(Long id, String field) {

        if (id == null || id <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid " + field + " is required"
            );
        }
    }

    // =====================================================
    // VALIDATE QUANTITY
    // =====================================================

    private BigDecimal validateQuantity(
            BigDecimal quantity,
            StockItem stockItem) {

        if (quantity == null || quantity.signum() <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Required quantity must be greater than zero"
            );
        }

        BigDecimal normalized =
                quantity.stripTrailingZeros();

        if (normalized.scale() > 3 ||
                quantity.compareTo(
                        new BigDecimal("99999999999.999")
                ) > 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid material quantity"
            );
        }

        String unit = stockItem.getUnit();

        if ("PCS".equals(unit)) {

            if (normalized.scale() > 0) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "PCS items require whole-number quantities"
                );
            }

        } else if (!"L".equals(unit) &&
                !"ML".equals(unit)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid stock item measurement unit"
            );
        }

        return quantity;
    }

    // =====================================================
    // ENTITY TO DTO
    // =====================================================

    private ServiceMaterialDTO convertToDTO(
            ServiceMaterial entity) {

        ServiceMaterialDTO dto =
                new ServiceMaterialDTO();

        dto.setId(entity.getId());

        dto.setServiceItemId(
                entity.getServiceItem().getId()
        );

        dto.setServiceName(
                entity.getServiceItem().getName()
        );

        dto.setStockItemId(
                entity.getStockItem().getId()
        );

        dto.setStockItemName(
                entity.getStockItem().getItemName()
        );

        dto.setUnit(
                entity.getStockItem().getUnit()
        );

        dto.setRequiredQuantity(
                entity.getRequiredQuantity()
        );

        dto.setBillingType(
                entity.getBillingType()
        );

        return dto;
    }

    // =====================================================
    // FIND MATERIAL
    // =====================================================

    private ServiceMaterial findMaterial(Long id) {

        validateId(id, "material ID");

        return repository.findById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Service material not found"
                        )
                );
    }

    // =====================================================
    // ADD MATERIAL
    // =====================================================

    @Override
    public ServiceMaterialDTO addMaterial(
            ServiceMaterialDTO dto) {

        if (dto == null || dto.getId() != null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid material request"
            );
        }

        validateId(
                dto.getServiceItemId(),
                "service item ID"
        );

        validateId(
                dto.getStockItemId(),
                "stock item ID"
        );

        if (dto.getBillingType() == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Material billing type is required"
            );
        }

        ServiceItem serviceItem =
                serviceItemRepository
                        .findById(dto.getServiceItemId())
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
                    "Service item is inactive"
            );
        }

        StockItem stockItem =
                stockItemRepository
                        .findById(dto.getStockItemId())
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Stock item not found"
                                )
                        );

        if (!stockItem.isActive()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Stock item is inactive"
            );
        }

        BigDecimal quantity = validateQuantity(
                dto.getRequiredQuantity(),
                stockItem
        );

        if (repository.existsByServiceItemIdAndStockItemId(
                dto.getServiceItemId(),
                dto.getStockItemId())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Material already exists for this service"
            );
        }

        ServiceMaterial entity =
                new ServiceMaterial();

        entity.setServiceItem(serviceItem);
        entity.setStockItem(stockItem);
        entity.setRequiredQuantity(quantity);
        entity.setBillingType(dto.getBillingType());

        ServiceMaterial saved =
                repository.save(entity);

        return convertToDTO(saved);
    }

    // =====================================================
    // GET MATERIALS BY SERVICE ITEM
    // =====================================================

    @Override
    @Transactional(readOnly = true)
    public List<ServiceMaterialDTO>
    getMaterialsByServiceItemId(Long serviceItemId) {

        validateId(serviceItemId, "service item ID");

        if (!serviceItemRepository.existsById(
                serviceItemId)) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Service item not found"
            );
        }

        return repository
                .findByServiceItemId(serviceItemId)
                .stream()
                .map(this::convertToDTO)
                .toList();
    }

    // =====================================================
    // GET MATERIAL BY ID
    // =====================================================

    @Override
    @Transactional(readOnly = true)
    public ServiceMaterialDTO getMaterialById(Long id) {

        return convertToDTO(findMaterial(id));
    }

    // =====================================================
    // UPDATE MATERIAL
    // =====================================================

    @Override
    public ServiceMaterialDTO updateMaterial(
            Long id,
            ServiceMaterialDTO dto) {

        if (dto == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Material details are required"
            );
        }

        ServiceMaterial existing =
                findMaterial(id);

        // Existing service and stock associations are fixed
        if (dto.getServiceItemId() != null &&
                !dto.getServiceItemId().equals(
                        existing.getServiceItem().getId())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Service item association cannot be changed"
            );
        }

        if (dto.getStockItemId() != null &&
                !dto.getStockItemId().equals(
                        existing.getStockItem().getId())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Stock item association cannot be changed"
            );
        }

        if (!Boolean.TRUE.equals(
                existing.getServiceItem().getIsActive())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Service item is inactive"
            );
        }

        if (!existing.getStockItem().isActive()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Stock item is inactive"
            );
        }

        if (dto.getRequiredQuantity() != null) {

            existing.setRequiredQuantity(
                    validateQuantity(
                            dto.getRequiredQuantity(),
                            existing.getStockItem()
                    )
            );
        }

        if (dto.getBillingType() != null) {

            existing.setBillingType(
                    dto.getBillingType()
            );
        }

        ServiceMaterial saved =
                repository.save(existing);

        return convertToDTO(saved);
    }

    // =====================================================
    // REMOVE MATERIAL
    // =====================================================

    @Override
    public void removeMaterial(Long id) {

        ServiceMaterial entity = findMaterial(id);

        repository.delete(entity);
    }
}