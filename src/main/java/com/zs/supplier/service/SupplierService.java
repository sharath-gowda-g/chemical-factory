package com.zs.supplier.service;

import com.zs.supplier.dto.SupplierUpdateRequest;
import com.zs.audit.Audited;
import com.zs.common.exception.DuplicateResourceException;
import com.zs.common.exception.InvalidRequestException;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.product.model.Product;
import com.zs.product.service.ProductService;
import com.zs.supplier.dto.SupplierProductRequest;
import com.zs.supplier.dto.SupplierProductResponse;
import com.zs.supplier.dto.SupplierRequest;
import com.zs.supplier.dto.SupplierResponse;
import com.zs.supplier.model.Supplier;
import com.zs.supplier.model.SupplierProduct;
import com.zs.supplier.repository.SupplierProductRepository;
import com.zs.supplier.repository.SupplierRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Service class implementing business logic for chemical supplier management.
 */
@Service
@RequiredArgsConstructor
public class SupplierService {

    /** Stable, deterministic list order (oldest first) so clients see consistent ordering. */
    private static final Sort OLDEST_FIRST = Sort.by("id");

    /**
     * Sourcing preference: cheapest first; on equal price the nearest supplier (unknown distance
     * last); then the oldest supplier record, so the order is always deterministic.
     */
    public static final Comparator<SupplierProduct> SOURCING_PREFERENCE = Comparator
            .comparing(SupplierProduct::getUnitPrice)
            .thenComparing(sp -> sp.getSupplier().getDistanceKm(), Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(sp -> sp.getSupplier().getId());

    private final SupplierRepository supplierRepository;
    private final SupplierProductRepository supplierProductRepository;
    private final ProductService productService;

    /**
     * Creates and saves a new supplier record with rating and approval defaults.
     *
     * @param request Supplier request payload.
     * @return Mapped SupplierResponse.
     * @throws DuplicateResourceException If supplierCode already exists.
     */
    @Transactional
    @Audited(action = "SUPPLIER_CREATED", entityType = "Supplier", details = "#result.supplierCode + ' ' + #result.name")
    public SupplierResponse createSupplier(SupplierRequest request) {
        if (supplierRepository.existsBySupplierCode(request.getSupplierCode())) {
            throw new DuplicateResourceException("Supplier", "supplierCode", request.getSupplierCode());
        }

        Supplier supplier = Supplier.builder()
                .supplierCode(request.getSupplierCode().trim().toUpperCase())
                .name(request.getName().trim())
                .email(request.getEmail())
                .phone(request.getPhone())
                .address(request.getAddress())
                .distanceKm(request.getDistanceKm())
                .isActive(true)
                .build();

        Supplier saved = supplierRepository.save(supplier);
        return mapToResponse(saved);
    }

    /**
     * Finds a supplier by database ID.
     *
     * @param id Supplier database ID.
     * @return SupplierResponse.
     * @throws ResourceNotFoundException If supplier does not exist.
     */
    @Transactional(readOnly = true)
    public SupplierResponse getSupplierById(Long id) {
        Supplier supplier = supplierRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier", "id", id));
        return mapToResponse(supplier);
    }

    /**
     * Finds a supplier by unique code.
     *
     * @param supplierCode Supplier code string.
     * @return SupplierResponse.
     * @throws ResourceNotFoundException If supplier does not exist.
     */
    @Transactional(readOnly = true)
    public SupplierResponse getSupplierByCode(String supplierCode) {
        Supplier supplier = supplierRepository.findBySupplierCode(supplierCode)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier", "supplierCode", supplierCode));
        return mapToResponse(supplier);
    }

    /**
     * Returns all registered suppliers.
     *
     * @return List of all SupplierResponses.
     */
    @Transactional(readOnly = true)
    public List<SupplierResponse> getAllSuppliers() {
        return supplierRepository.findAll(OLDEST_FIRST).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Loads a supplier entity for use by other modules (e.g. to reference it from a purchase order).
     *
     * @throws ResourceNotFoundException If supplier is not found.
     */
    @Transactional(readOnly = true)
    public Supplier getSupplierEntity(Long id) {
        return supplierRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier", "id", id));
    }

    /**
     * Updates a supplier's details, distance and active flag; the supplier code never changes.
     * Inactive suppliers are skipped by automatic sourcing and cannot receive purchase orders.
     */
    @Transactional
    @Audited(action = "SUPPLIER_UPDATED", entityType = "Supplier",
            details = "#result.supplierCode + (#request.active ? '' : ' (INACTIVE)')")
    public SupplierResponse updateSupplier(Long id, SupplierUpdateRequest request) {
        Supplier supplier = getSupplierEntity(id);
        supplier.setName(request.getName().trim());
        supplier.setEmail(request.getEmail());
        supplier.setPhone(request.getPhone());
        supplier.setAddress(request.getAddress());
        supplier.setDistanceKm(request.getDistanceKm());
        supplier.setIsActive(request.getActive());
        return mapToResponse(supplierRepository.save(supplier));
    }

    // ------------------------------------------------------------------ supplier catalog

    /** The chemicals a supplier can supply, with price and maximum supply quantity. */
    @Transactional(readOnly = true)
    public List<SupplierProductResponse> getCatalog(Long supplierId) {
        getSupplierEntity(supplierId);
        return supplierProductRepository.findBySupplierIdOrderByProductCodeAsc(supplierId).stream()
                .map(SupplierProductResponse::from)
                .collect(Collectors.toList());
    }

    /**
     * Adds a chemical to a supplier's catalog, or updates its price and maximum supply quantity.
     * Purchase orders already placed keep the price they were placed at.
     */
    @Transactional
    @Audited(action = "SUPPLIER_CATALOG_SAVED", entityType = "SupplierProduct",
            details = "#result.supplierCode + ' supplies ' + #result.productCode + ' @ ' + #result.unitPrice"
                    + " + ' max ' + #result.maxSupplyQuantity")
    public SupplierProductResponse saveCatalogEntry(Long supplierId, Long productId, SupplierProductRequest request) {
        Supplier supplier = getSupplierEntity(supplierId);
        Product product = productService.getProductEntity(productId);
        if (!product.getProductType().canBePurchased()) {
            throw new InvalidRequestException("Product " + product.getCode() + " is made in the factory (FINISHED) and cannot be bought from suppliers.");
        }
        SupplierProduct entry = supplierProductRepository.findBySupplierIdAndProductId(supplierId, productId)
                .orElseGet(() -> SupplierProduct.builder().supplier(supplier).product(product).build());
        entry.setUnitPrice(request.getUnitPrice());
        entry.setMaxSupplyQuantity(request.getMaxSupplyQuantity());
        return SupplierProductResponse.from(supplierProductRepository.save(entry));
    }

    /** Removes a chemical from a supplier's catalog. */
    @Transactional
    @Audited(action = "SUPPLIER_CATALOG_REMOVED", entityType = "SupplierProduct",
            entityId = "#supplierId + '/' + #productId")
    public void removeCatalogEntry(Long supplierId, Long productId) {
        SupplierProduct entry = supplierProductRepository.findBySupplierIdAndProductId(supplierId, productId)
                .orElseThrow(() -> new ResourceNotFoundException("SupplierProduct", "supplierId/productId", supplierId + "/" + productId));
        supplierProductRepository.delete(entry);
    }

    /** All suppliers' offers for one chemical, in sourcing preference order (see {@link #SOURCING_PREFERENCE}). */
    @Transactional(readOnly = true)
    public List<SupplierProductResponse> getOffersForProduct(Long productId) {
        return getOfferEntitiesForProduct(productId).stream()
                .map(SupplierProductResponse::from)
                .collect(Collectors.toList());
    }

    // ------------------------------------------------------------------ module API for other modules

    /** Offer entities for one chemical, in sourcing preference order; for procurement planning. */
    @Transactional(readOnly = true)
    public List<SupplierProduct> getOfferEntitiesForProduct(Long productId) {
        return supplierProductRepository.findByProductId(productId).stream()
                .filter(sp -> Boolean.TRUE.equals(sp.getSupplier().getIsActive()))
                .filter(sp -> sp.getProduct().getProductType().canBePurchased())
                .sorted(SOURCING_PREFERENCE)
                .collect(Collectors.toList());
    }

    /**
     * Checks that a supplier may be ordered from for a chemical, in the given quantity.
     *
     * @throws InvalidRequestException if the supplier does not supply the chemical, or the quantity
     *                                 exceeds its maximum supply quantity.
     */
    @Transactional(readOnly = true)
    public SupplierProduct requireOffer(Long supplierId, Long productId, BigDecimal quantity) {
        SupplierProduct offer = supplierProductRepository.findBySupplierIdAndProductId(supplierId, productId)
                .orElseThrow(() -> {
                    Supplier supplier = getSupplierEntity(supplierId);
                    Product product = productService.getProductEntity(productId);
                    return new InvalidRequestException(String.format(
                            "Supplier %s does not supply %s. Add it to the supplier's catalog first.",
                            supplier.getSupplierCode(), product.getCode()));
                });
        if (!Boolean.TRUE.equals(offer.getSupplier().getIsActive())) {
            throw new InvalidRequestException("Supplier " + offer.getSupplier().getSupplierCode() + " is inactive.");
        }
        if (!Boolean.TRUE.equals(offer.getProduct().getIsActive())) {
            throw new InvalidRequestException("Product " + offer.getProduct().getCode() + " is inactive.");
        }
        if (!offer.getProduct().getProductType().canBePurchased()) {
            throw new InvalidRequestException("Product " + offer.getProduct().getCode() + " is made in the factory and is not bought.");
        }
        if (quantity.compareTo(offer.getMaxSupplyQuantity()) > 0) {
            throw new InvalidRequestException(String.format(
                    "Supplier %s can supply at most %s %s of %s per order (requested %s).",
                    offer.getSupplier().getSupplierCode(), offer.getMaxSupplyQuantity().stripTrailingZeros().toPlainString(),
                    offer.getProduct().getUnitOfMeasure(), offer.getProduct().getCode(), quantity.stripTrailingZeros().toPlainString()));
        }
        return offer;
    }

    /**
     * Maps Supplier entity to response DTO.
     *
     * @param s Supplier entity.
     * @return Mapped SupplierResponse.
     */
    private SupplierResponse mapToResponse(Supplier s) {
        return SupplierResponse.builder()
                .id(s.getId())
                .supplierCode(s.getSupplierCode())
                .name(s.getName())
                .email(s.getEmail())
                .phone(s.getPhone())
                .address(s.getAddress())
                .distanceKm(s.getDistanceKm())
                .isActive(s.getIsActive())
                .createdAt(s.getCreatedAt())
                .updatedAt(s.getUpdatedAt())
                .build();
    }
}
