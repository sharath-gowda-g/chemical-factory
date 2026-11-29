package com.zs.sales.repository;

import com.zs.sales.model.SalesOrderLine;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

/** Sales order lines. Only the sales module may use it. */
@Repository
public interface SalesOrderLineRepository extends JpaRepository<SalesOrderLine, Long> {

    @EntityGraph(attributePaths = {"salesOrder"})
    List<SalesOrderLine> findByIdIn(Collection<Long> ids);
}
