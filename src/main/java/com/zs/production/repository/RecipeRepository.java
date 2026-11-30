package com.zs.production.repository;

import com.zs.production.model.Recipe;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RecipeRepository extends JpaRepository<Recipe, Long> {

    @EntityGraph(attributePaths = {"product", "lines", "lines.component"})
    Optional<Recipe> findByProductId(Long productId);

    @EntityGraph(attributePaths = {"product"})
    List<Recipe> findAll(Sort sort);

    boolean existsByProductId(Long productId);

    @EntityGraph(attributePaths = {"product", "lines", "lines.component"})
    List<Recipe> findByProductIdIn(Collection<Long> productIds);
}
