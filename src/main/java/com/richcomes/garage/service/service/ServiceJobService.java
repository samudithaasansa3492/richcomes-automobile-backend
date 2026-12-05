package com.richcomes.garage.service.service;

import com.richcomes.garage.service.dto.ServiceJobDTO;
import com.richcomes.garage.service.entity.ServiceJob;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface ServiceJobService {

    ServiceJobDTO createJob(ServiceJobDTO jobDTO);

    List<ServiceJobDTO> getAllJobs();

    ServiceJobDTO getJobById(Long id);

    ServiceJobDTO getJobByJobNo(String jobNo);

    ServiceJobDTO updateJob(Long id, ServiceJobDTO jobDTO);

    ServiceJobDTO updateJobStatus(
            Long id,
            ServiceJob.JobStatus status
    );

    void deleteJob(Long id);

    // ADVANCED JOB SEARCH
    Page<ServiceJobDTO> searchJobs(
            String jobNo,
            String vehicleNumber,
            Long customerId,
            UUID technicianId,
            ServiceJob.JobStatus status,
            LocalDate fromDate,
            LocalDate toDate,
            Pageable pageable
    );
}