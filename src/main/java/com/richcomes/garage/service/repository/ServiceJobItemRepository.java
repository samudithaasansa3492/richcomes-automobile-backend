package com.richcomes.garage.service.repository;

import com.richcomes.garage.service.entity.ServiceJobItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ServiceJobItemRepository extends JpaRepository<ServiceJobItem, Long> {

    List<ServiceJobItem> findByServiceJobId(Long serviceJobId);

    @org.springframework.data.jpa.repository.Query("SELECT i.serviceJob.id FROM ServiceJobItem i WHERE i.id = :id")
    java.util.Optional<Long> findServiceJobIdByItemId(@org.springframework.data.repository.query.Param("id") Long id);
}