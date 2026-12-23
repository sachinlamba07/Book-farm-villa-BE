package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.FlashSale;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface FlashSaleRepository extends JpaRepository<FlashSale, String> {

    @Query("select f from FlashSale f left join fetch f.properties "
            + "where f.enabled = true and f.startsAt <= :now and f.endsAt > :now "
            + "order by f.discountPercentage desc, f.createdAt desc, f.id desc")
    List<FlashSale> findActiveCandidates(@Param("now") Instant now);
}
