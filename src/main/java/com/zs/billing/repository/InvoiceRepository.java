package com.zs.billing.repository;

import com.zs.billing.model.Invoice;
import com.zs.common.enums.InvoiceStatus;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

    @EntityGraph(attributePaths = {"customer", "salesOrder"})
    List<Invoice> findAll(Sort sort);

    @EntityGraph(attributePaths = {"customer", "salesOrder"})
    List<Invoice> findByStatusIn(Collection<InvoiceStatus> statuses, Sort sort);

    @EntityGraph(attributePaths = {"customer", "salesOrder"})
    List<Invoice> findByCustomerId(Long customerId, Sort sort);

    Optional<Invoice> findBySalesOrderId(Long salesOrderId);

    boolean existsBySalesOrderId(Long salesOrderId);

    /** Row-locks an invoice so two payments recorded at once cannot both pass the outstanding check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invoice i where i.id = :id")
    Optional<Invoice> findByIdForUpdate(@Param("id") Long id);

    @Query(value = "select nextval('invoice_number_seq')", nativeQuery = true)
    long nextInvoiceNumberSequence();
}
