package com.example.booking.repo;

import com.example.booking.domain.Slot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface SlotRepo extends JpaRepository<Slot, Long> {

    Optional<Slot> findByIdAndAdminId(Long id, Long adminId);

    List<Slot> findByAdminIdAndStartAtGreaterThanOrderByStartAtAsc(Long adminId, Instant after);

    List<Slot> findByAdminIdAndStatusAndStartAtGreaterThanOrderByStartAtAsc(Long adminId, Slot.Status status, Instant after);

    /** Атомарно занять место. Возвращает число обновлённых строк (0 — мест нет или слот отменён). */
    @Transactional
    @Modifying
    @Query("update Slot s set s.bookedCount = s.bookedCount + 1 " +
           "where s.id = :id and s.status = :active and s.bookedCount < s.capacity")
    int tryIncrement(@Param("id") Long id, @Param("active") Slot.Status active);

    @Transactional
    @Modifying
    @Query("update Slot s set s.bookedCount = s.bookedCount - 1 where s.id = :id and s.bookedCount > 0")
    int decrement(@Param("id") Long id);

    @Transactional
    @Modifying
    @Query("update Slot s set s.status = :cancelled, s.cancelledAt = :now, s.cancelReason = :reason, s.bookedCount = 0 " +
           "where s.id = :id and s.status = :active")
    int markCancelled(@Param("id") Long id, @Param("active") Slot.Status active,
                      @Param("cancelled") Slot.Status cancelled,
                      @Param("now") Instant now, @Param("reason") String reason);

    List<Slot> findByAdminId(Long adminId);
}
