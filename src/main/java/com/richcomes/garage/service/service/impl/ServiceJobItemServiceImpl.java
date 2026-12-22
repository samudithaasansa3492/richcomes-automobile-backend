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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.math.RoundingMode;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class ServiceJobItemServiceImpl implements ServiceJobItemService {

    private final ServiceJobItemRepository repository;
    private final ServiceJobRepository jobRepository;
    private final ServiceItemRepository itemRepository;

    @Autowired
    public ServiceJobItemServiceImpl(ServiceJobItemRepository repository, ServiceJobRepository jobRepository, ServiceItemRepository itemRepository) {
        this.repository = repository;
        this.jobRepository = jobRepository;
        this.itemRepository = itemRepository;
    }

    private ServiceJobItemDTO convertToDTO(ServiceJobItem entity) {
        ServiceJobItemDTO dto = new ServiceJobItemDTO();
        dto.setId(entity.getId());
        if (entity.getServiceJob() != null) {
            dto.setServiceJobId(entity.getServiceJob().getId());
        }
        if (entity.getServiceItem() != null) {
            dto.setServiceItemId(entity.getServiceItem().getId());
        }
        dto.setServiceDescriptionSnapshot(entity.getServiceDescriptionSnapshot());
        dto.setLabourHours(entity.getLabourHours());
        dto.setLabourRate(entity.getLabourRate());
        dto.setTotalAmount(entity.getTotalAmount());
        return dto;
    }

    private ServiceJob requireEditableJob(Long jobId) {
        if (jobId == null || jobId <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid Job Card required");
        var job = jobRepository.findLockedById(jobId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job Card not found"));
        if (job.getStatus() != ServiceJob.JobStatus.PENDING && job.getStatus() != ServiceJob.JobStatus.IN_PROGRESS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Job Card no longer accepts changes");
        }
        return job;
    }

    @Override
    @Transactional
    public ServiceJobItemDTO addJobItem(ServiceJobItemDTO dto) {
        if (dto == null || dto.getId() != null || dto.getServiceItemId() == null || dto.getServiceItemId() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "New labour line requires a valid service item");
        }
        var job = requireEditableJob(dto.getServiceJobId());
        var item = itemRepository.findLockedById(dto.getServiceItemId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Service item not found"));
        if (!Boolean.TRUE.equals(item.getIsActive()) || item.getCategory() == null
                || !Boolean.TRUE.equals(item.getCategory().getIsActive())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Active service and category required");
        }
        Double hours = dto.getLabourHours();
        BigDecimal rate = item.getDefaultLabourRate();
        String description = item.getName();
        if (hours == null || !Double.isFinite(hours) || hours <= 0 || hours > 99999999999.999
                || BigDecimal.valueOf(hours).stripTrailingZeros().scale() > 3) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Labour hours must be positive with at most three decimal places");
        }
        if (rate == null || rate.signum() <= 0 || rate.compareTo(new BigDecimal("99999999999999999.99")) > 0
                || rate.stripTrailingZeros().scale() > 2 || description == null || description.isBlank()
                || description.codePointCount(0, description.length()) > 255) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Catalogue has no valid hourly price or description");
        }
        BigDecimal total = BigDecimal.valueOf(hours).multiply(rate).setScale(2, RoundingMode.HALF_UP);
        if (total.signum() <= 0 || total.compareTo(new BigDecimal("99999999999999999.99")) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Labour line total outside supported monetary range");
        }
        var entity = new ServiceJobItem();
        entity.setServiceJob(job);
        entity.setServiceItem(item);
        entity.setServiceDescriptionSnapshot(description.trim());
        entity.setLabourHours(hours);
        entity.setLabourRate(rate.setScale(2));
        entity.setTotalAmount(total);
        return convertToDTO(repository.save(entity));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ServiceJobItemDTO> getItemsByJobId(Long jobId) {
        return repository.findByServiceJobId(jobId).stream()
                .map(this::convertToDTO).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void removeJobItem(Long id) {
        if (id == null || id <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid labour line ID required");
        Long parent = repository.findServiceJobIdByItemId(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Labour line not found"));
        requireEditableJob(parent);
        var line = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Labour line not found"));
        if (!parent.equals(line.getServiceJob().getId())) throw new ResponseStatusException(HttpStatus.CONFLICT, "Labour line association changed");
        repository.delete(line);
    }
}
