package com.zs;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Main entry point for the Chemical-Factory Spring Boot Application.
 */
@SpringBootApplication
public class ChemicalFactoryApplication {

    /**
     * Boots the Spring application context.
     *
     * @param args Command line arguments.
     */
    public static void main(String[] args) {
        SpringApplication.run(ChemicalFactoryApplication.class, args);
    }
}
