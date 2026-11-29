package com.zs.inventory.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the shelf-life check at startup and every day (default 00:05, {@code app.inventory.expiry-check-cron}).
 * Dispatch already ignores expired stock on its own; this job makes the status visible and records it
 * in the stock ledger.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class LotExpiryJob {

    private final InventoryStockService inventoryStockService;

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        run();
    }

    @Scheduled(cron = "${app.inventory.expiry-check-cron:0 5 0 * * *}")
    public void daily() {
        run();
    }

    private void run() {
        try {
            InventoryStockService.ExpiryRunResult result = inventoryStockService.expireLots();
            if (result.expiredCount() > 0) {
                log.warn("Shelf-life check: {} lot(s) expired and blocked from dispatch: {}", result.expiredCount(), result.lotNumbers());
            }
        } catch (RuntimeException e) {
            log.error("Shelf-life check failed; it will run again at the next schedule", e);
        }
    }
}
