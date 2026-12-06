package com.richcomes.garage.service.repository;

import com.richcomes.garage.service.entity.ServiceQuotationItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ServiceQuotationItemRepository
        extends JpaRepository<ServiceQuotationItem, Long> {

    List<ServiceQuotationItem> findByQuotationIdOrderByIdAsc(
            Long quotationId
    );

    void deleteByQuotationId(Long quotationId);
}