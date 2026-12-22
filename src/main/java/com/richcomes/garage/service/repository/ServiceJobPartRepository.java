
package com.richcomes.garage.service.repository;

import com.richcomes.garage.service.entity.ServiceJobPart;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ServiceJobPartRepository
        extends JpaRepository<ServiceJobPart, Long> {

    List<ServiceJobPart> findByServiceJobId(Long serviceJobId);

    @Query("""
            SELECT part.serviceJob.id
            FROM ServiceJobPart part
            WHERE part.id = :id
            """)
    Optional<Long> findServiceJobIdByPartId(
            @Param("id") Long id
    );
}
