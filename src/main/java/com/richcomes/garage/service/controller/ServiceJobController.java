package com.richcomes.garage.service.controller;

import com.richcomes.garage.service.dto.ServiceJobDTO;
import com.richcomes.garage.service.entity.ServiceJob;
import com.richcomes.garage.service.service.ServiceJobService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/service-jobs")
@CrossOrigin(origins = "*")
public class ServiceJobController {

    private final ServiceJobService service;

    @Autowired
    public ServiceJobController(ServiceJobService service) {
        this.service = service;
    }

    // CREATE JOB
    @PostMapping
    public ResponseEntity<ServiceJobDTO> createJob(
            @RequestBody ServiceJobDTO jobDTO) {

        return ResponseEntity.ok(service.createJob(jobDTO));
    }

    // GET ALL JOBS
    @GetMapping
    public ResponseEntity<List<ServiceJobDTO>> getAllJobs() {

        return ResponseEntity.ok(service.getAllJobs());
    }

    // GET JOB BY ID
    @GetMapping("/{id}")
    public ResponseEntity<ServiceJobDTO> getJobById(
            @PathVariable Long id) {

        return ResponseEntity.ok(service.getJobById(id));
    }

    // GET JOB BY JOB NUMBER
    @GetMapping("/job-no/{jobNo}")
    public ResponseEntity<ServiceJobDTO> getJobByJobNo(
            @PathVariable String jobNo) {

        return ResponseEntity.ok(service.getJobByJobNo(jobNo));
    }

    // ADVANCED JOB SEARCH
    @GetMapping("/search")
    public ResponseEntity<Page<ServiceJobDTO>> searchJobs(

            @RequestParam(required = false)
            String jobNo,

            @RequestParam(required = false)
            String vehicleNumber,

            @RequestParam(required = false)
            Long customerId,

            @RequestParam(required = false)
            UUID technicianId,

            @RequestParam(required = false)
            ServiceJob.JobStatus status,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate fromDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate toDate,

            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(defaultValue = "20")
            int size) {

        Pageable pageable = createPageable(page, size);

        return ResponseEntity.ok(
                service.searchJobs(
                        jobNo,
                        vehicleNumber,
                        customerId,
                        technicianId,
                        status,
                        fromDate,
                        toDate,
                        pageable
                )
        );
    }

    // GET PENDING JOBS
    @GetMapping("/pending")
    public ResponseEntity<Page<ServiceJobDTO>> getPendingJobs(

            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(defaultValue = "20")
            int size) {

        Pageable pageable = createPageable(page, size);

        return ResponseEntity.ok(
                service.searchJobs(
                        null,
                        null,
                        null,
                        null,
                        ServiceJob.JobStatus.PENDING,
                        null,
                        null,
                        pageable
                )
        );
    }

    // PAGINATION VALIDATION
    private Pageable createPageable(int page, int size) {

        if (page < 0 || size < 1 || size > 100) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid page or page size"
            );
        }

        return PageRequest.of(
                page,
                size,
                Sort.by(
                        Sort.Order.desc("jobDate"),
                        Sort.Order.desc("id")
                )
        );
    }

    // UPDATE JOB
    @PutMapping("/{id}")
    public ResponseEntity<ServiceJobDTO> updateJob(
            @PathVariable Long id,
            @RequestBody ServiceJobDTO jobDTO) {

        return ResponseEntity.ok(
                service.updateJob(id, jobDTO)
        );
    }

    // UPDATE JOB STATUS
    @PatchMapping("/{id}/status")
    public ResponseEntity<ServiceJobDTO> updateJobStatus(
            @PathVariable Long id,
            @RequestParam ServiceJob.JobStatus status) {

        return ResponseEntity.ok(
                service.updateJobStatus(id, status)
        );
    }

    // DELETE JOB
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteJob(
            @PathVariable Long id) {

        service.deleteJob(id);

        return ResponseEntity.ok().build();
    }
}