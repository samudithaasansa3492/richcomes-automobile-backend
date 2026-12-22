package com.richcomes.garage.service.repository;

import com.richcomes.garage.service.entity.ServiceItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ServiceItemRepository extends JpaRepository<ServiceItem, Long> {

    List<ServiceItem> findByCategoryId(Long categoryId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT s FROM ServiceItem s WHERE s.id = :id")
    java.util.Optional<ServiceItem> findLockedById(@org.springframework.data.repository.query.Param("id") Long id);
}