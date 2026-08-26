package com.zs.customer.repository;

import com.zs.customer.model.Customer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Spring Data JPA repository for Customer account entities.
 */
@Repository
public interface CustomerRepository extends JpaRepository<Customer, Long> {

    /**
     * Checks if a customer code is already registered.
     *
     * @param customerCode Unique customer code string.
     * @return true if exists, false otherwise.
     */
    boolean existsByCustomerCode(String customerCode);

    /**
     * Finds a customer by their unique code.
     *
     * @param customerCode Unique customer code string.
     * @return Optional containing the Customer if found.
     */
    Optional<Customer> findByCustomerCode(String customerCode);
    //Prevents NullPointerException
//    Without Optional, if a database query finds no record, it returns null. Any
//    subsequent call like customer.getName() would crash the application with a
//    NullPointerException.
}
