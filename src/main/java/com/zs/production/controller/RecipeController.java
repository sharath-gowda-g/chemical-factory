package com.zs.production.controller;

import com.zs.common.response.ApiResponse;
import com.zs.production.dto.RecipeRequest;
import com.zs.production.dto.RecipeResponse;
import com.zs.production.service.RecipeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/recipes")
@RequiredArgsConstructor
@Tag(name = "Recipes", description = "Bills of materials: the raw materials needed to make a finished chemical")
public class RecipeController {

    private final RecipeService recipeService;

    @GetMapping
    @Operation(summary = "All recipes with their current material cost")
    public ResponseEntity<ApiResponse<List<RecipeResponse>>> getRecipes() {
        return ResponseEntity.ok(ApiResponse.ok(recipeService.getRecipes()));
    }

    @GetMapping("/{productId}")
    @Operation(summary = "The recipe of a product")
    public ResponseEntity<ApiResponse<RecipeResponse>> getRecipe(@PathVariable Long productId) {
        return ResponseEntity.ok(ApiResponse.ok(recipeService.getRecipe(productId)));
    }

    @PutMapping("/{productId}")
    @Operation(summary = "Create or replace a product's recipe (also updates its raw material cost)")
    public ResponseEntity<ApiResponse<RecipeResponse>> saveRecipe(@PathVariable Long productId,
                                                                  @Valid @RequestBody RecipeRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(recipeService.saveRecipe(productId, request), "Recipe saved"));
    }

    @DeleteMapping("/{productId}")
    @Operation(summary = "Delete a product's recipe (planned batches keep their own copy)")
    public ResponseEntity<ApiResponse<Void>> deleteRecipe(@PathVariable Long productId) {
        recipeService.deleteRecipe(productId);
        return ResponseEntity.ok(ApiResponse.ok(null, "Recipe deleted"));
    }
}
