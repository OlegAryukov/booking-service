package com.example.booking;

import com.example.booking.domain.Slot;
import com.example.booking.repo.SlotRepo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Доказывает инвариант: атомарный инкремент не пропускает больше capacity участников
 * при одновременных запросах.
 */
@SpringBootTest
class SlotConcurrencyTest {

    @Autowired
    private SlotRepo slotRepo;

    @Test
    void capacityIsNeverExceeded() throws Exception {
        Slot slot = slotRepo.save(new Slot(1L, Instant.now().plus(1, ChronoUnit.HOURS), 2));

        int workers = 20;
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();

        for (int i = 0; i < workers; i++) {
            results.add(pool.submit(() -> {
                start.await();
                return slotRepo.tryIncrement(slot.getId(), Slot.Status.ACTIVE);
            }));
        }
        start.countDown();

        int successful = 0;
        for (Future<Integer> f : results) {
            successful += f.get();
        }
        pool.shutdown();

        assertEquals(2, successful, "ровно capacity запросов должны занять место");

        Slot reloaded = slotRepo.findById(slot.getId()).orElseThrow();
        assertEquals(2, reloaded.getBookedCount());
    }
}
