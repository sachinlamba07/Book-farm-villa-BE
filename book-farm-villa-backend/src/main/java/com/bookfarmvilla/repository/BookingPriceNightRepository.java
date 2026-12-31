package com.bookfarmvilla.repository;

import com.bookfarmvilla.entity.BookingPriceNight;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BookingPriceNightRepository extends JpaRepository<BookingPriceNight, String> {
    List<BookingPriceNight> findByBooking_IdOrderByNightDateAsc(String bookingId);
}
