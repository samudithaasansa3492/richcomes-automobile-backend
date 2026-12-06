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
                    HttpStatus.CONFLICT,
                    "Invalid service price"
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

            // FIXED PRICING
            case FIXED -> {

                BigDecimal price = pricing.getFixedPrice();

                validatePrice(price);

                entity.setLabourHours(1.0);
                entity.setLabourRate(price);
                entity.setTotalAmount(price);
            }

            // HOURLY PRICING
            case HOURLY -> {

                Double hours = dto.getLabourHours();

                if (hours == null) {

                    hours =
                            item.getStandardLabourHours();
                }

                if (hours == null ||
                        !Double.isFinite(hours) ||
                        hours <= 0) {

                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Labour hours must be greater than zero"
                    );
                }

                BigDecimal rate =
                        pricing.getLabourRate();

                validatePrice(rate);

                BigDecimal total =
                        BigDecimal.valueOf(hours)
                                .multiply(rate)
                                .setScale(
                                        2,
                                        RoundingMode.HALF_UP
                                );

                if (total.compareTo(
                        new BigDecimal(
                                "99999999999999999.99"
                        )
                ) > 0) {

                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Calculated amount exceeds supported range"
                    );
                }

                entity.setLabourHours(hours);
                entity.setLabourRate(rate);
                entity.setTotalAmount(total);
            }

            // FREE PRICING
            case FREE -> {

                entity.setLabourHours(1.0);

                entity.setLabourRate(
                        BigDecimal.ZERO
                );

                entity.setTotalAmount(
                        BigDecimal.ZERO
                );
            }
        }
    }

    // =====================================================
    // ADD SERVICE ITEM TO JOB
    // =====================================================

    @Override
    public ServiceJobItemDTO addJobItem(
            ServiceJobItemDTO dto) {

        if (dto == null ||
                dto.getServiceJobId() == null ||
                dto.getServiceItemId() == null ||
                dto.getServiceJobId() <= 0 ||
                dto.getServiceItemId() <= 0 ||
                dto.getId() != null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid job ID and service item ID are required"
            );
        }

        // Lock existing job
        ServiceJob job = jobRepository
                .findLockedById(dto.getServiceJobId())
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Service job not found"
                        )
                );

        validateJobStatus(job);

        // Find catalogue service
        ServiceItem item = itemRepository
                .findById(dto.getServiceItemId())
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Service item not found"
                        )
                );

        if (!Boolean.TRUE.equals(
                item.getIsActive())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Service item is inactive"
            );
        }

        // Get actual vehicle type
        String vehicleType =
                resolveVehicleType(job);

        // Resolve vehicle-specific or default price
        ServiceVehiclePricingDTO pricing =
                vehiclePricingService.resolvePricing(
                        item.getId(),
                        vehicleType
                );

        ServiceJobItem entity =
                new ServiceJobItem();

        entity.setServiceJob(job);
        entity.setServiceItem(item);

        // Calculate final service charge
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