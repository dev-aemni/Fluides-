package com.example.simulation

data class PowderIngredient(
    val material: MaterialType,
    val ratioPercent: Int,
    val partsLabel: String
)

data class PowderRecipe(
    val id: String,
    val targetMaterial: MaterialType,
    val name: String,
    val formula: String,
    val subtitle: String,
    val reactionTag: String,
    val ingredients: List<PowderIngredient>
)

object PowderRecipeRegistry {
    val recipes: List<PowderRecipe> = listOf(
        PowderRecipe(
            id = "blast_powder",
            targetMaterial = MaterialType.BLAST_POWDER,
            name = "Blast Powder",
            formula = "Ox+C+S",
            subtitle = "Classic fast-burning sandbox powder that emits a radial shockwave & sparks.",
            reactionTag = "Shockwave + Sparks",
            ingredients = listOf(
                PowderIngredient(MaterialType.OXIDISER_SALT, 75, "15 parts"),
                PowderIngredient(MaterialType.CHARCOAL_DUST, 15, "3 parts"),
                PowderIngredient(MaterialType.SULFUR_POWDER, 10, "2 parts")
            )
        ),
        PowderRecipe(
            id = "sparkler_dust",
            targetMaterial = MaterialType.SPARKLER_DUST,
            name = "Sparkler Dust",
            formula = "Ox+Al+Mg+Cu",
            subtitle = "Celebratory fountain mix that sprays vivid colorful sparks instead of blasting.",
            reactionTag = "Colorful Fountain",
            ingredients = listOf(
                PowderIngredient(MaterialType.OXIDISER_SALT, 50, "10 parts"),
                PowderIngredient(MaterialType.ALUMINUM_DUST, 25, "5 parts"),
                PowderIngredient(MaterialType.MAGNESIUM_GRAIN, 15, "3 parts"),
                PowderIngredient(MaterialType.COPPER_SALT, 10, "2 parts")
            )
        ),
        PowderRecipe(
            id = "thermite",
            targetMaterial = MaterialType.THERMITE,
            name = "Thermite Powder",
            formula = "Fe₂O₃+Al",
            subtitle = "Extreme-heat metallic blend (2,750°C) that melts basalt/steel and fuses sand.",
            reactionTag = "2,750°C Molten Slag",
            ingredients = listOf(
                PowderIngredient(MaterialType.IRON_OXIDE, 75, "3 parts"),
                PowderIngredient(MaterialType.ALUMINUM_DUST, 25, "1 part")
            )
        ),
        PowderRecipe(
            id = "flash_powder",
            targetMaterial = MaterialType.FLASH_POWDER,
            name = "Flash Powder",
            formula = "Ox+Mg",
            subtitle = "High-energy magnesium oxidiser mix for an intense blinding white flash & pulse.",
            reactionTag = "White Flash + Pulse",
            ingredients = listOf(
                PowderIngredient(MaterialType.OXIDISER_SALT, 60, "3 parts"),
                PowderIngredient(MaterialType.MAGNESIUM_GRAIN, 40, "2 parts")
            )
        ),
        PowderRecipe(
            id = "smoke_flare",
            targetMaterial = MaterialType.SMOKE_FLARE,
            name = "Smoke Flare Dust",
            formula = "Ox+S+C+Si",
            subtitle = "Moderated slow-burn pyrotechnic mix producing thick billowing smoke plumes.",
            reactionTag = "Dense Smoke Plume",
            ingredients = listOf(
                PowderIngredient(MaterialType.OXIDISER_SALT, 45, "9 parts"),
                PowderIngredient(MaterialType.SULFUR_POWDER, 25, "5 parts"),
                PowderIngredient(MaterialType.CHARCOAL_DUST, 20, "4 parts"),
                PowderIngredient(MaterialType.SAND, 10, "2 parts")
            )
        )
    )
}
