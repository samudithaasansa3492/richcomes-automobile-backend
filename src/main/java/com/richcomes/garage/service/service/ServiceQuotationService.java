package com.richcomes.garage.service.service;

import com.richcomes.garage.service.dto.ServiceQuotationDTO;
import com.richcomes.garage.service.entity.ServiceQuotation.QuotationStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;

public interface ServiceQuotationService {

    // CREATE QUOTATION
    ServiceQuotationDTO createQuotation(
            ServiceQuotationDTO quotationDTO
    );

    // GET QUOTATION BY ID
    ServiceQuotationDTO getQuotationById(Long id);

    // GET QUOTATION BY NUMBER
    ServiceQuotationDTO getQuotationByNo(
            String quotationNo
    );

    // UPDATE DRAFT QUOTATION
    ServiceQuotationDTO updateQuotation(
            Long id,
            ServiceQuotationDTO quotationDTO
    );

    // ISSUE QUOTATION
    ServiceQuotationDTO issueQuotation(Long id);

    // CANCEL QUOTATION
    ServiceQuotationDTO cancelQuotation(Long id);

    // ESTIMATE HISTORY AND ADVANCED SEARCH
    Page<ServiceQuotationDTO> searchQuotations(
            String quotationNo,
            Long customerId,
            Long vehicleId,
            QuotationStatus status,
            LocalDate fromDate,
            LocalDate toDate,
            Pageable pageable
    );
}