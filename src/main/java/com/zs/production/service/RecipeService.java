package com.zs.production.service;

import com.zs.audit.Audited;
import com.zs.common.exception.ResourceNotFoundException;
import com.zs.product.model.Product;
import com.zs.product.service.ProductService;
import com.zs.production.dto.RecipeRequest;
import com.zs.production.dto.RecipeResponse;
import com.zs.production.model.Recipe;
import com.zs.production.model.RecipeLine;
import com.zs.production.repository.RecipeRepository;
import com.zs.supplier.model.SupplierProduct;
import com.zs.supplier.service.SupplierService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Recipes (bills of materials). Saving a recipe also sets the product's raw material cost to the
 * recipe's material cost per unit, so order costing uses what the ingredients really cost.
 */
@Service
@RequiredArgsConstructor
public class RecipeService {

    private final RecipeRepository recipeRepository;
    private final ProductService productService;
    private final SupplierService supplierService;

    @Transactional(readOnly = true)
    public List<RecipeResponse> getRecipes() {
        return recipeRepository.findAll(Sort.by("id")).stream()
                .map(r -> toResponse(recipeRepository.findByProductId(r.getProduct().getId()).orElseThrow()))
                .toList();
    }

    @Transactional(readOnly = true)
    public RecipeResponse getRecipe(Long productId) {
        return toResponse(getRecipeEntity(productId));
    }

    /**
     * Creates or replaces a product's recipe.
     *
     * @throws com.zs.common.exception.BusinessRuleViolationException if the product cannot be made or an ingredient is not allowed
     */
    @Transactional
    @Audited(action = "RECIPE_SAVED", entityType = "Recipe", entityId = "#productId",
            details = "#result.productCode + ': ' + #result.ingredients.size() + ' ingredient(s) per ' + #result.outputQuantity + ', material ₹' + #result.materialCostPerUnit + '/unit'")
    public RecipeResponse saveRecipe(Long productId, RecipeRequest request) {
        Product product = productService.getProductEntity(productId);
        Recipe recipe = recipeRepository.findByProductId(productId).orElseGet(() -> Recipe.forProduct(product));
        if (!product.getProductType().canBeProduced()) {
            Recipe.forProduct(product); // throws with the reason
        }
        List<RecipeLine> lines = new ArrayList<>();
        for (RecipeRequest.Ingredient ingredient : request.getIngredients()) {
            lines.add(RecipeLine.builder()
                    .component(productService.getProductEntity(ingredient.getProductId()))
                    .quantity(ingredient.getQuantity())
                    .build());
        }
        recipe.define(request.getOutputQuantity(), lines, request.getNotes());
        Recipe saved = recipeRepository.save(recipe);
        RecipeResponse response = toResponse(saved);
        productService.updateRawMaterialCostFromRecipe(productId, response.getMaterialCostPerUnit());
        return response;
    }

    @Transactional
    @Audited(action = "RECIPE_DELETED", entityType = "Recipe", entityId = "#productId")
    public void deleteRecipe(Long productId) {
        recipeRepository.delete(getRecipeEntity(productId));
    }

    // ------------------------------------------------------------------ module API

    @Transactional(readOnly = true)
    public boolean hasRecipe(Long productId) {
        return recipeRepository.existsByProductId(productId);
    }

    @Transactional(readOnly = true)
    public Recipe getRecipeEntity(Long productId) {
        return recipeRepository.findByProductId(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Recipe", "productId", productId));
    }

    // ------------------------------------------------------------------ internals

    private RecipeResponse toResponse(Recipe recipe) {
        List<RecipeResponse.Ingredient> ingredients = new ArrayList<>();
        BigDecimal perRun = BigDecimal.ZERO;
        for (RecipeLine line : recipe.getLines()) {
            Product component = line.getComponent();
            List<SupplierProduct> offers = supplierService.getOfferEntitiesForProduct(component.getId());
            boolean fromSupplier = !offers.isEmpty();
            BigDecimal unitCost = fromSupplier ? offers.get(0).getUnitPrice() : component.fallbackRawMaterialCost();
            BigDecimal lineCost = line.getQuantity().multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
            perRun = perRun.add(lineCost);
            ingredients.add(RecipeResponse.Ingredient.builder()
                    .lineNumber(line.getLineNumber())
                    .productId(component.getId())
                    .productCode(component.getCode())
                    .productName(component.getName())
                    .unit(component.getUnitOfMeasure())
                    .quantity(line.getQuantity())
                    .unitCost(unitCost)
                    .costSource(fromSupplier ? "SUPPLIER" : "PRODUCT")
                    .lineCost(lineCost)
                    .build());
        }
        Product product = recipe.getProduct();
        return RecipeResponse.builder()
                .productId(product.getId())
                .productCode(product.getCode())
                .productName(product.getName())
                .unit(product.getUnitOfMeasure())
                .outputQuantity(recipe.getOutputQuantity())
                .notes(recipe.getNotes())
                .ingredients(ingredients)
                .materialCostPerRun(perRun)
                .materialCostPerUnit(perRun.divide(recipe.getOutputQuantity(), 4, RoundingMode.HALF_UP))
                .updatedAt(recipe.getUpdatedAt() != null ? recipe.getUpdatedAt() : recipe.getCreatedAt())
                .build();
    }
}
