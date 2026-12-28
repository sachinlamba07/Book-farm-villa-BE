package com.bookfarmvilla.repository;

import com.bookfarmvilla.dto.response.PropertyCardBaseRow;
import com.bookfarmvilla.entity.enums.PropertyType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Set;

/** Projection-only listing query; avoids loading entity graphs and does not use EntityManager. */
public interface PropertyCardQueryRepository extends Repository<com.bookfarmvilla.entity.Property, String> {
    @Query(value = """
            select new com.bookfarmvilla.dto.response.PropertyCardBaseRow(
                p.id, p.slug, p.title, p.type, p.latitude, p.longitude, p.city, p.address,
                p.capacity, p.startingPrice, p.endingPrice, p.ratingAverage, p.ratingCount,
                p.weekendPrice, p.minGuests, p.extraGuestPrice, p.pricePerPlate, p.bedrooms)
            from Property p
            where p.status = com.bookfarmvilla.entity.enums.ListingStatus.ACTIVE
              and p.type in :types
              and (cast(:city as String) is null or lower(p.city) = lower(cast(:city as String)))
              and (cast(:keyword as String) is null
                   or lower(p.title) like concat('%', lower(cast(:keyword as String)), '%')
                   or lower(p.city) like concat('%', lower(cast(:keyword as String)), '%')
                   or lower(coalesce(p.address, '')) like concat('%', lower(cast(:keyword as String)), '%'))
              and (:minCapacity is null or p.capacity >= :minCapacity)
              and (:maxCapacity is null or p.capacity <= :maxCapacity)
            """,
            countQuery = """
            select count(p) from Property p
            where p.status = com.bookfarmvilla.entity.enums.ListingStatus.ACTIVE
              and p.type in :types
              and (cast(:city as String) is null or lower(p.city) = lower(cast(:city as String)))
              and (cast(:keyword as String) is null
                   or lower(p.title) like concat('%', lower(cast(:keyword as String)), '%')
                   or lower(p.city) like concat('%', lower(cast(:keyword as String)), '%')
                   or lower(coalesce(p.address, '')) like concat('%', lower(cast(:keyword as String)), '%'))
              and (:minCapacity is null or p.capacity >= :minCapacity)
              and (:maxCapacity is null or p.capacity <= :maxCapacity)
            """)
    Page<PropertyCardBaseRow> findCards(
            @Param("types") Set<PropertyType> types,
            @Param("city") String city,
            @Param("keyword") String keyword,
            @Param("minCapacity") Integer minCapacity,
            @Param("maxCapacity") Integer maxCapacity,
            Pageable pageable);
}
