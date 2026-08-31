package com.zs.product.initializer;

import com.zs.product.service.ProductService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Initializes the default fixed chemical catalog on application startup if the catalog is empty.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProductCatalogInitializer {

    private final ProductService productService;

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        log.info("Checking chemical manufacturing product catalog...");
        productService.seedDefaultProductsIfEmpty();
        log.info("Chemical manufacturing catalog verified.");
    }
}
