package com.example.simulation

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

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
    val ingredients: List<PowderIngredient>,
    val isCustom: Boolean = false,
    val defaultGrains: Int = 240,
    val customIngredientGrains: List<Int>? = null
)

object PowderRecipeRegistry {
    private const val PREFS_NAME = "fluides_custom_powder_mixes"
    private const val KEY_RECIPES = "custom_powder_recipes_json"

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

    @Volatile
    private var customRecipesList: List<PowderRecipe> = emptyList()

    fun customRecipes(): List<PowderRecipe> = customRecipesList

    fun allRecipes(): List<PowderRecipe> = recipes + customRecipesList

    fun computeNormalizedPercentages(grainWeights: List<Int>): List<Int> {
        if (grainWeights.isEmpty()) return emptyList()
        val sanitized = grainWeights.map { it.coerceAtLeast(1) }
        val total = sanitized.sum().coerceAtLeast(1)
        val exacts = sanitized.map { (it * 100.0) / total }
        val floors = exacts.map { it.toInt() }.toMutableList()
        var rem = 100 - floors.sum()
        val order = exacts.indices.sortedByDescending { exacts[it] - floors[it] }
        var cursor = 0
        while (rem > 0 && order.isNotEmpty()) {
            floors[order[cursor % order.size]]++
            rem--
            cursor++
        }
        return floors
    }

    fun buildCustomRecipe(
        id: String,
        name: String,
        entries: List<Pair<MaterialType, Int>>
    ): PowderRecipe {
        val valid = entries.filter { it.first.phase == PhaseState.POWDER && it.second > 0 }
            .ifEmpty { listOf(MaterialType.OXIDISER_SALT to 120, MaterialType.CHARCOAL_DUST to 120) }
        val grainsList = valid.map { it.second.coerceIn(1, 2000) }
        val total = grainsList.sum().coerceIn(10, 2400)
        val pcts = computeNormalizedPercentages(grainsList)
        val ingredients = valid.mapIndexed { idx, (mat, g) ->
            PowderIngredient(
                material = mat,
                ratioPercent = pcts[idx],
                partsLabel = "$g grains"
            )
        }
        val cleanName = name.trim().ifBlank { "Custom Powder Mix" }
        val formulaStr = valid.take(4).joinToString("+") {
            it.first.formula.substringBefore("(").take(5)
        }
        return PowderRecipe(
            id = id.ifBlank { "custom_${System.currentTimeMillis()}" },
            targetMaterial = valid.maxByOrNull { it.second }?.first ?: MaterialType.BLAST_POWDER,
            name = cleanName,
            formula = formulaStr,
            subtitle = "Custom powder blend • ${valid.size} powders ($total grains batch)",
            reactionTag = "Custom Ratio Mix",
            ingredients = ingredients,
            isCustom = true,
            defaultGrains = total,
            customIngredientGrains = grainsList
        )
    }

    fun saveCustomRecipe(context: Context?, recipe: PowderRecipe): PowderRecipe {
        val normalized = recipe.copy(isCustom = true)
        val idx = customRecipesList.indexOfFirst { it.id == normalized.id }
        val next = if (idx >= 0) {
            customRecipesList.toMutableList().apply { this[idx] = normalized }
        } else {
            customRecipesList + normalized
        }
        customRecipesList = next
        context?.let { saveToPrefs(it, next) }
        return normalized
    }

    fun deleteCustomRecipe(context: Context?, id: String): Boolean {
        val next = customRecipesList.filterNot { it.id == id }
        if (next.size == customRecipesList.size) return false
        customRecipesList = next
        context?.let { saveToPrefs(it, next) }
        return true
    }

    fun loadFromPrefs(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_RECIPES, null) ?: return
            val arr = JSONArray(raw)
            val loaded = mutableListOf<PowderRecipe>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val id = obj.optString("id", "").ifBlank { continue }
                val name = obj.optString("name", "Custom Mix")
                val ingArr = obj.optJSONArray("ingredients") ?: continue
                val pairs = mutableListOf<Pair<MaterialType, Int>>()
                for (j in 0 until ingArr.length()) {
                    val ingObj = ingArr.getJSONObject(j)
                    val matId = ingObj.optInt("materialId", 0).toByte()
                    val mat = MaterialType.fromId(matId)
                    val grains = ingObj.optInt("grains", 20).coerceIn(1, 2000)
                    if (mat.phase == PhaseState.POWDER) {
                        pairs += mat to grains
                    }
                }
                if (pairs.isNotEmpty()) {
                    loaded += buildCustomRecipe(id, name, pairs)
                }
            }
            customRecipesList = loaded
        } catch (_: Exception) {
        }
    }

    private fun saveToPrefs(context: Context, list: List<PowderRecipe>) {
        try {
            val arr = JSONArray()
            list.forEach { recipe ->
                val obj = JSONObject()
                obj.put("id", recipe.id)
                obj.put("name", recipe.name)
                val ingArr = JSONArray()
                val grainsList = recipe.customIngredientGrains
                recipe.ingredients.forEachIndexed { idx, ing ->
                    val ingObj = JSONObject()
                    ingObj.put("materialId", ing.material.id.toInt())
                    ingObj.put("grains", grainsList?.getOrNull(idx) ?: ((recipe.defaultGrains * ing.ratioPercent) / 100f).roundToInt().coerceAtLeast(1))
                    ingArr.put(ingObj)
                }
                obj.put("ingredients", ingArr)
                arr.put(obj)
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_RECIPES, arr.toString())
                .apply()
        } catch (_: Exception) {
        }
    }
}
