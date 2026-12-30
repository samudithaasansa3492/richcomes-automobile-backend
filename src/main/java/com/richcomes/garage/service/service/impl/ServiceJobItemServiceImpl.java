package com.richcomes.garage.service.service.impl;

import com.richcomes.garage.service.dto.ServiceJobItemDTO;
import com.richcomes.garage.service.dto.ServiceVehiclePricingDTO;
import com.richcomes.garage.service.entity.ServiceJob;
import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.entity.ServiceJobItem;
import com.richcomes.garage.service.repository.ServiceJobItemRepository;
import com.richcomes.garage.service.repository.ServiceJobRepository;
import com.richcomes.garage.service.repository.ServiceItemRepository;
import com.richcomes.garage.service.service.ServiceJobItemService;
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
import java.util.List;
import java.util.stream.Collectors;

@Service
@Transactional
public class ServiceJobItemServiceImpl
        implements ServiceJobItemService {

    private static final BigDecimal MAX_MONEY =
            new BigDecimal("99999999999999999.99");

    private static final int MAX_DESCRIPTION_LENGTH = 255;

    private final ServiceJobItemRepository repository;
    private final ServiceJobRepository jobRepository;
    private final ServiceItemRepository itemRepository;
    private final VehicleService vehicleService;
    private final ServiceVehiclePricingService vehiclePricingService;

    @Autowired
    public ServiceJobItemServiceImpl(
            ServiceJobItemRepository repository,
            ServiceJobRepository jobRepository,
            ServiceItemRepository itemRepository,
            VehicleService vehicleService,
            ServiceVehiclePricingService vehiclePricingService) {

        this.repository = repository;
        this.jobRepository = jobRepository;
        this.itemRepository = itemRepository;
        this.vehicleService = vehicleService;
        this.vehiclePricingService = vehiclePricingService;
    }

    // =====================================================
    // ENTITY TO DTO
    // =====================================================

    private ServiceJobItemDTO convertToDTO(
            ServiceJobItem entity) {

        ServiceJobItemDTO dto = new ServiceJobItemDTO();

        dto.setId(entity.getId());

        if (entity.getServiceJob() != null) {

            dto.setServiceJobId(
                    entity.getServiceJob().getId()
            );
        }

        if (entity.getServiceItem() != null) {

            dto.setServiceItemId(
                    entity.getServiceItem().getId()
            );
        }

        // Read persisted snapshots, not live catalogue values.
        dto.setServiceDescriptionSnapshot(
                entity.getServiceDescriptionSnapshot()
        );

        dto.setLabourHours(entity.getLabourHours());
        dto.setLabourRate(entity.getLabourRate());
        dto.setTotalAmount(entity.getTotalAmount());

        return dto;
    }

    // =====================================================
    // VALIDATE JOB STATUS
    // =====================================================

    private void validateJobStatus(ServiceJob job) {

        if (job.getStatus() != ServiceJob.JobStatus.PENDING &&
                job.getStatus() !=
                        ServiceJob.JobStatus.IN_PROGRESS) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Service items cannot be modified for this job status"
            );
        }
    }

    // =====================================================
    // VALIDATE CLIENT REQUEST
    // =====================================================

    private void validateCreateRequest(
            ServiceJobItemDTO dto) {

        if (dto == null ||
                dto.getServiceJobId() == null ||
                dto.getServiceItemId() == null ||
                dto.getServiceJobId() <= 0 ||
                dto.getServiceItemId() <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid job ID and service item ID are required"
            );
        }

        if (dto.getId() != null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Client-controlled job item ID is not allowed"
            );
        }

        if (dto.getServiceDescriptionSnapshot() != null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Service description snapshot is server controlled"
            );
        }

        if (dto.getLabourRate() != null ||
                dto.getTotalAmount() != null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Labour rate and total amount are server controlled"
            );
        }

        if (dto.getLabourHours() != null) {

            validateLabourHours(dto.getLabourHours());
        }
    }

    // =====================================================
    // RESOLVE AUTHORITATIVE DESCRIPTION
    // =====================================================

    private String resolveServiceDescription(
            ServiceItem item) {

        String description = item.getDescription();

        if (description == null ||
                description.isBlank()) {

            description = item.getName();
        }

        if (description == null ||
                description.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Service catalogue description is missing"
            );
        }

        description = description.trim();

        if (description.codePointCount(
                0, description.length()
        ) > MAX_DESCRIPTION_LENGTH) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Service description exceeds 255 characters"
            );
        }

        return description;
    }

    // =====================================================
    // VALIDATE LABOUR HOURS
    // =====================================================

    private void validateLabourHours(Double hours) {

        if (hours == null ||
                !Double.isFinite(hours) ||
                hours <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Labour hours must be finite and greater than zero"
            );
        }
    }

    // =====================================================
    // VALIDATE AUTHORITATIVE PRICE
    // =====================================================

    private void validatePrice(BigDecimal price) {

        if (price == null ||
                price.signum() <= 0 ||
                price.stripTrailingZeros().scale() > 2 ||
                price.compareTo(MAX_MONEY) > 0) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid authoritative service price"
            );
        }
    }

    // =====================================================
    // VALIDATE CALCULATED LINE TOTAL
    // =====================================================

    private void validateLineTotal(BigDecimal total) {

        if (total == null ||
                total.signum() <= 0 ||
                total.compareTo(MAX_MONEY) > 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Calculated charge must be positive and within supported range"
            );
        }
    }

    // =====================================================
    // GET VEHICLE TYPE FROM JOB CARD
    // =====================================================

    private String resolveVehicleType(ServiceJob job) {

        if (job.getVehicleId() == null ||
                job.getVehicleId() <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Job does not have a valid vehicle"
            );
        }

        Vehicle vehicle =
                vehicleService.getVehicleEntityById(
                        job.getVehicleId()
                );

        if (vehicle == null) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Vehicle not found"
            );
        }

        if (vehicle.getVehicleType() == null ||
                vehicle.getVehicleType().isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Vehicle type is not configured"
            );
        }

        return vehicle.getVehicleType();
    }

    // =====================================================
    // AUTOMATIC PRICE CALCULATION
    // =====================================================

    private void calculatePrice(
            ServiceJobItem entity,
            ServiceItem item,
            ServiceJobItemDTO dto,
            ServiceVehiclePricingDTO pricing) {

        if (pricing == null ||
                item.getPricingType() == null ||
                pricing.getPricingType() !=
                        item.getPricingType()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Service pricing is not configured correctly"
            );
        }

        switch (item.getPricingType()) {

            // =============================================
            // FIXED PRICING
            // =============================================

            case FIXED -> {

                BigDecimal price =
                        pricing.getFixedPrice();

                validatePrice(price);

                price = price.setScale(
                        2,
                        RoundingMode.UNNECESSARY
                );

                entity.setLabourHours(1.0);
                entity.setLabourRate(price);
                entity.setTotalAmount(price);
            }

            // =============================================
            // HOURLY PRICING
            // =============================================

            case HOURLY -> {

                Double hours = dto.getLabourHours();

                if (hours == null) {

                    hours =
                            item.getStandardLabourHours();
                }

                validateLabourHours(hours);

                BigDecimal rate =
                        pricing.getLabourRate();

                validatePrice(rate);

                rate = rate.setScale(
                        2,
                        RoundingMode.UNNECESSARY
                );

                BigDecimal quantity =
                        BigDecimal.valueOf(hours);

                BigDecimal total =
                        quantity.multiply(rate)
                                .setScale(
                                        2,
                                        RoundingMode.HALF_UP
                                );

                validateLineTotal(total);

                entity.setLabourHours(hours);
                entity.setLabourRate(rate);
                entity.setTotalAmount(total);
            }

            // =============================================
            // FREE PRICING
            // =============================================

            case FREE -> {

                BigDecimal zero =
                        BigDecimal.ZERO.setScale(2);

                entity.setLabourHours(1.0);
                entity.setLabourRate(zero);
                entity.setTotalAmount(zero);
            }
        }
    }

    // =====================================================
    // ADD SERVICE ITEM TO JOB
    // =====================================================

    @Override
    public ServiceJobItemDTO addJobItem(
            ServiceJobItemDTO dto) {

        validateCreateRequest(dto);

        // Lock parent Job Card before any mutation.
        ServiceJob job = jobRepository
                .findLockedById(dto.getServiceJobId())
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Service job not found"
                        )
                );

        validateJobStatus(job);

        // Resolve authoritative catalogue service.
        ServiceItem item = itemRepository
                .findById(dto.getServiceItemId())
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Service item not found"
                        )
                );

        if (!Boolean.TRUE.equals(item.getIsActive())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Service item is inactive"
            );
        }

        String descriptionSnapshot =
                resolveServiceDescription(item);

        String vehicleType =
                resolveVehicleType(job);

        ServiceVehiclePricingDTO pricing =
                vehiclePricingService.resolvePricing(
                        item.getId(),
                        vehicleType
                );

        ServiceJobItem entity =
                new ServiceJobItem();

        entity.setServiceJob(job);
        entity.setServiceItem(item);

        // Capture description at line acceptance.
        entity.setServiceDescriptionSnapshot(
                descriptionSnapshot
        );

        // Capture accepted quantity, rate and line total.
        calculatePrice(
                entity,
                item,
                dto,
                pricing
        );

        ServiceJobItem saved =
                repository.save(entity);

        return convertToDTO(saved);
    }

    // =====================================================
    // GET SERVICE ITEMS BY JOB ID
    // =====================================================

    @Override
    @Transactional(readOnly = true)
    public List<ServiceJobItemDTO> getItemsByJobId(
            Long jobId) {

        if (jobId == null || jobId <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid Job Card ID is required"
            );
        }

        return repository
                .findByServiceJobId(jobId)
                .stream()
                .map(this::convertToDTO)
                .collect(Collectors.toList());
    }

    // =====================================================
    // REMOVE SERVICE ITEM
    // =====================================================

    @Override
    public void removeJobItem(Long id) {

        if (id == null || id <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid job item ID is required"
            );
        }

        ServiceJobItem item = repository.findById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Job item not found"
                        )
                );

        ServiceJob job = jobRepository
                .findLockedById(
                        item.getServiceJob().getId()
                )
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Service job not found"
                        )
                );

        validateJobStatus(job);

        repository.delete(item);
    }
}