package com.example.booking.repo;

import com.example.booking.domain.Booking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BookingRepo extends JpaRepository<Booking, Long> {

    Optional<Booking> findFirstBySlotIdAndClientIdAndStatus(Long slotId, Long clientId, Booking.Status status);

    List<Booking> findByClientIdOrderByCreatedAtDesc(Long clientId);

    List<Booking> findBySlotIdIn(Collection<Long> slotIds);

    List<Booking> findBySlotIdAndStatus(Long slotId, Booking.Status status);

    @Transactional
    @Modifying
    @Query("update Booking b set b.status = :cancelled, b.cancelledAt = :now, b.cancelledBy = :by, " +
           "b.cancelReason = :reason, b.activeRef = null " +
           "where b.id = :id and b.status = :active")
    int cancel(@Param("id") Long id, @Param("active") Booking.Status active,
               @Param("cancelled") Booking.Status cancelled,
               @Param("now") Instant now, @Param("by") Booking.CancelledBy by,
               @Param("reason") String reason);
}
