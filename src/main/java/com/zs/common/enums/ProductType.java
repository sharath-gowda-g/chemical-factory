package com.zs.common.enums;

/** What a chemical is for: bought as a raw material, made and sold, or both. */
public enum ProductType {
    /** Bought from suppliers and used in recipes; not sold to customers. */
    RAW_MATERIAL,
    /** Made in the factory from a recipe and sold; not bought from suppliers. */
    FINISHED,
    /** Can be bought, made and sold. */
    BOTH;

    public boolean canBeSold() {
        return this != RAW_MATERIAL;
    }

    public boolean canBePurchased() {
        return this != FINISHED;
    }

    /** Can be made by a recipe. */
    public boolean canBeProduced() {
        return this != RAW_MATERIAL;
    }

    /** Can be an ingredient of a recipe. */
    public boolean canBeIngredient() {
        return this != FINISHED;
    }
}
