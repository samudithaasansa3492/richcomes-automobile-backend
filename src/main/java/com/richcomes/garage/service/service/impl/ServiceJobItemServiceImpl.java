package com.richcomes.garage.service.service.impl;

import com.richcomes.garage.service.dto.ServiceJobItemDTO;
import com.richcomes.garage.service.entity.ServiceJob;
import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.entity.ServiceJobItem;
import com.richcomes.garage.service.repository.ServiceJobItemRepository;
import com.richcomes.garage.service.repository.ServiceJobRepository;
import com.richcomes.garage.service.repository.ServiceItemRepository;
import com.richcomes.garage.service.service.ServiceJobItemService;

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

    @Autowired
    public ServiceJobItemServiceImpl(
            ServiceJobItemRepository repository,
            ServiceJobRepository jobRepository,
            ServiceItemRepository itemRepository) {

        this.repository = repository;
        this.jobRepository = jobRepository;
        this.itemRepository = itemRepository;
    }

    // ENTITY TO DTO
    private ServiceJobItemDTO convertToDTO(ServiceJobItem entity) {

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

    // VALIDATE JOB STATUS
    private void validateJobStatus(ServiceJob job) {

        if (job.getStatus() != ServiceJob.JobStatus.PENDING &&
                job.getStatus() != ServiceJob.JobStatus.IN_PROGRESS) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Service items cannot be modified for this job status"
            );
        }
    }

    // VALIDATE PRICE
    private void validatePrice(BigDecimal price) {

        if (price == null ||
                price.signum() <= 0 ||
                price.stripTrailingZeros().scale() > 2 ||
                price.compareTo(
                        new BigDecimal("99999999999999999.99")
                ) > 0) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid service catalogue price"
            );
        }
    }

    // AUTOMATIC PRICE CALCULATION
    private void calculatePrice(
            ServiceJobItem entity,
            ServiceItem item,
            ServiceJobItemDTO dto) {

        if (item.getPricingType() == null) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Service pricing has not been configured"
            );
        }

        switch (item.getPricingType()) {

            case FIXED -> {

                BigDecimal price = item.getFixedPrice();

                validatePrice(price);

                entity.setLabourHours(1.0);
                entity.setLabourRate(price);
                entity.setTotalAmount(price);
            }

            case HOURLY -> {

                Double hours = dto.getLabourHours();

                if (hours == null) {
                    hours = item.getStandardLabourHours();
                }

                if (hours == null ||
                        !Double.isFinite(hours) ||
                        hours <= 0) {

                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Labour hours must be greater than zero"
                    );
                }

                BigDecimal rate = item.getDefaultLabourRate();

                validatePrice(rate);

                BigDecimal total = BigDecimal.valueOf(hours)
                        .multiply(rate)
                        .setScale(2, RoundingMode.HALF_UP);

                if (total.compareTo(
                        new BigDecimal("99999999999999999.99")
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

            case FREE -> {

                entity.setLabourHours(1.0);
                entity.setLabourRate(BigDecimal.ZERO);
                entity.setTotalAmount(BigDecimal.ZERO);
            }
        }
    }

    // ADD SERVICE ITEM TO JOB
    @Override
    public ServiceJobItemDTO addJobItem(ServiceJobItemDTO dto) {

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

        ServiceJob job = jobRepository
                .findLockedById(dto.getServiceJobId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Service job not found"
                ));

        validateJobStatus(job);

        ServiceItem item = itemRepository
                .findById(dto.getServiceItemId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Service item not found"
                ));

        if (!Boolean.TRUE.equals(item.getIsActive())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Service item is inactive"
            );
        }

        ServiceJobItem entity = new ServiceJobItem();

        entity.setServiceJob(job);
        entity.setServiceItem(item);

        calculatePrice(entity, item, dto);

        ServiceJobItem saved = repository.save(entity);

        return convertToDTO(saved);
    }

    // GET SERVICE ITEMS BY JOB ID
    @Override
    @Transactional(readOnly = true)
    public List<ServiceJobItemDTO> getItemsByJobId(Long jobId) {

        return repository.findByServiceJobId(jobId)
                .stream()
                .map(this::convertToDTO)
                .collect(Collectors.toList());
    }

    // REMOVE SERVICE ITEM
    @Override
    public void removeJobItem(Long id) {

        ServiceJobItem item = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Job item not found"
                ));

        ServiceJob job = jobRepository
                .findLockedById(item.getServiceJob().getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Service job not found"
                ));

        validateJobStatus(job);

        repository.delete(item);
    }
}