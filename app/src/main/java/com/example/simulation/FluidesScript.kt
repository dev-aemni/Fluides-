package com.example.simulation

import java.util.Locale
import kotlin.math.roundToInt

enum class ScriptBlockKind(val label: String) {
    POWDER("Powder"),
    FLUID_MIX("FluidMix"),
    FLUID("Fluid"),
    TAP("Tap"),
    SOLID("Solid"),
    SCENE("Scene")
}

enum class ScriptAmountUnit(val suffix: String) {
    PERCENT("%"),
    GRAMS("g"),
    MILLILITERS("ml"),
    LITERS("l")
}

data class ScriptMaterialHint(
    val key: String,
    val materialId: Byte,
    val displayName: String,
    val phase: PhaseState
)

enum class ScriptDiagnosticSeverity {
    ERROR,
    WARNING
}

data class ScriptDiagnostic(
    val line: Int,
    val severity: ScriptDiagnosticSeverity,
    val message: String
)

data class ScriptIngredientEntry(
    val rawKey: String,
    val materialId: Byte,
    val quantity: Int
)

data class ParsedFluidesBlock(
    val kind: ScriptBlockKind,
    val startLine: Int,
    val name: String? = null,
    val formula: String? = null,
    val colorArgb: Int? = null,
    val accentArgb: Int? = null,
    val flameabilityXX: Int? = null,
    val flameabilityYY: Int? = null,
    val flammable: Boolean? = null,
    val density: Float? = null,
    val viscosity: Int? = null,
    val boilingPointC: Float? = null,
    val freezingPointC: Float? = null,
    val flashPointC: Float? = null,
    val autoIgnitionC: Float? = null,
    val burnTempC: Float? = null,
    val defaultTempC: Float? = null,
    val specificHeat: Float? = null,
    val thermalConductivity: Float? = null,
    val flameColorStyle: Byte? = null,
    val miscibility: MiscibilityGroup? = null,
    val isOxidizer: Boolean? = null,
    val producesSmoke: Boolean? = null,
    val isRocketPropellant: Boolean? = null,
    val baseMaterialId: Byte? = null,
    val mode: String? = null,
    val craftOnMix: Boolean? = null,
    val saveItem: Boolean? = null,
    val spawnNow: Boolean? = null,
    val amount: Int? = null,
    val posX: Int? = null,
    val posY: Int? = null,
    val radius: Int? = null,
    val power: Int? = null,
    val sensitivity: Int? = null,
    val unit: ScriptAmountUnit = ScriptAmountUnit.PERCENT,
    val ingredients: List<ScriptIngredientEntry> = emptyList()
)

data class ParsedFluidesScriptResult(
    val blocks: List<ParsedFluidesBlock>,
    val diagnostics: List<ScriptDiagnostic>
) {
    val hasErrors: Boolean get() = diagnostics.any { it.severity == ScriptDiagnosticSeverity.ERROR }
    val isValid: Boolean get() = blocks.isNotEmpty() && !hasErrors
}

object FluidesScriptSamples {
    val DEFAULT_SCRIPT: String = """
        @typ.Powder. // Can be Powder, FluidMix, Fluid, Tap, or Solid
        @name:(Test Pwdr)
        @color:#EAB308
        @maker{aluminium_dust(45), magnesium_grain(5), sand(50)}% // % default (or omit unit); also g, l, ml
        @.fluides
    """.trimIndent()

    val PRESETS: List<Pair<String, String>> = listOf(
        "Test Powder" to DEFAULT_SCRIPT,
        "Grams Blend" to """
            @typ.Powder.
            @name:(Flash Star Mix)
            @color:#38BDF8
            @mode:craft
            @maker{oxidiser_salt(140), titanium_powder(80), copper_salt(40)}g // Exact grams = grains
            @.fluides
        """.trimIndent(),
        "Pocketed Flare" to """
            @typ.Powder.
            @name:(Pocketed Smoke)
            @mode:pocketed // Scattered small pockets inside slow carrier
            @amount:320g
            @maker{charcoal_dust(72), smoke_flare(18), flash_powder(10)}%
            @.fluides
        """.trimIndent(),
        "Custom Fluid" to """
            @typ.Fluid.
            @name:(Hyper Blue Jet)
            @formula:(HBJ-9)
            @base:kerosene
            @color:#06B6D4
            @flameability:18/22 // XX=Burn Speed, YY=Ignition Heat
            @density:0.79
            @viscosity:2
            @flame_color:cyan
            @smoke:false
            @spawn:true
            @amount:6L
            @.fluides
        """.trimIndent(),
        "Fluid Mixing" to """
            @typ.FluidMix.
            @name:(Rocket Biprop)
            @mode:blended // blended or sequential
            @amount:45L
            @maker{kerosene(40), petrol(35), methanol(25)}%
            @.fluides
        """.trimIndent(),
        "Acid Bath (L)" to """
            @typ.FluidMix.
            @name:(Reactive Acid Bath)
            @mode:blended
            @maker{sulfuric_acid(20), h2o2(25)}l // Explicit L = 1,000 mL per liter
            @.fluides
        """.trimIndent(),
        "Yellow Tap" to """
            @typ.Tap.
            @base:water
            @pos:(81, 32)
            @radius:2
            @.fluides
        """.trimIndent(),
        "Concrete & Bomb" to """
            @typ.Solid.
            @base:concrete
            @color:#0EA5E9
            @pos:(81, 180)
            @radius:10
            @.fluides

            @typ.Solid.
            @base:exploder
            @power:9
            @sensitivity:8
            @pos:(81, 145)
            @radius:4
            @.fluides
        """.trimIndent()
    )
}

object FluidesScriptParser {
    private val aliasMap: Map<String, Byte> by lazy { buildAliasMap() }

    private fun normKey(raw: String): String =
        raw.trim()
            .lowercase(Locale.US)
            .replace("(", "")
            .replace(")", "")
            .replace("-", "_")
            .replace(" ", "_")
            .replace(".", "_")
            .replace("__", "_")

    private fun buildAliasMap(): Map<String, Byte> {
        val m = HashMap<String, Byte>(192)
        fun reg(id: Byte, vararg aliases: String) {
            aliases.forEach { a -> m[normKey(a)] = id }
        }
        MaterialType.entries.forEach { mat ->
            if (mat != MaterialType.EMPTY) {
                m[normKey(mat.name)] = mat.id
                m[normKey(mat.displayName)] = mat.id
                m[normKey(mat.displayName.substringBefore(" ("))] = mat.id
            }
        }
        reg(MaterialType.ALUMINUM_DUST.id, "aluminium_dust", "aluminum_dust", "al_dust", "aluminium_powder", "aluminum_powder")
        reg(MaterialType.SOLID_ALUMINUM.id, "solid_aluminium", "solid_aluminum", "aluminium", "aluminum", "aluminium_metal", "aluminum_metal")
        reg(MaterialType.MAGNESIUM_GRAIN.id, "magnesium_grain", "magnesium", "mg_grain", "mg")
        reg(MaterialType.SAND.id, "sand", "silica_sand", "silica", "sio2")
        reg(MaterialType.OXIDISER_SALT.id, "oxidiser_salt", "oxidizer_salt", "oxidiser", "oxidizer", "ox_salt")
        reg(MaterialType.CHARCOAL_DUST.id, "charcoal_dust", "charcoal")
        reg(MaterialType.COAL_DUST.id, "coal_dust")
        reg(MaterialType.SOLID_COAL.id, "solid_coal", "coal", "coal_block")
        reg(MaterialType.SULFUR_POWDER.id, "sulfur_powder", "sulphur_powder", "sulfur", "sulphur")
        reg(MaterialType.IRON_OXIDE.id, "iron_oxide", "iron_oxide_dust", "fe2o3", "rust")
        reg(MaterialType.IRON_FILINGS.id, "iron_filings", "iron_powder", "iron")
        reg(MaterialType.TITANIUM_POWDER.id, "titanium_powder", "ti_powder")
        reg(MaterialType.SOLID_TITANIUM.id, "solid_titanium", "titanium", "titanium_metal")
        reg(MaterialType.STRONTIUM_SALT.id, "strontium_salt", "strontium")
        reg(MaterialType.COPPER_SALT.id, "copper_salt", "cucl2")
        reg(MaterialType.WOOD_DUST.id, "wood_dust", "sawdust", "wood_sawdust")
        reg(MaterialType.ASH.id, "wood_ash", "ash")
        reg(MaterialType.TIN.id, "tin_powder", "tin", "sn")
        reg(MaterialType.SODIUM.id, "sodium_powder", "sodium")
        reg(MaterialType.SOLID_SODIUM.id, "solid_sodium", "sodium_metal", "na_solid")
        reg(MaterialType.SOLID_POTASSIUM.id, "solid_potassium", "potassium", "k_solid")
        reg(MaterialType.LITHIUM.id, "lithium", "li")
        reg(MaterialType.PHOSPHORUS.id, "white_phosphorus", "phosphorus", "p4")
        reg(MaterialType.CALCIUM_CARBIDE.id, "calcium_carbide", "carbide", "cac2")
        reg(MaterialType.BLAST_POWDER.id, "blast_powder", "gunpowder", "black_powder")
        reg(MaterialType.SPARKLER_DUST.id, "sparkler_dust", "sparkler")
        reg(MaterialType.FLASH_POWDER.id, "flash_powder", "flash")
        reg(MaterialType.THERMITE.id, "thermite", "thermite_powder")
        reg(MaterialType.SMOKE_FLARE.id, "smoke_flare", "smoke_flare_dust")
        reg(MaterialType.CRIMSON_FLARE_DUST.id, "crimson_flare", "crimson_flare_dust")
        reg(MaterialType.WHITE_FOUNTAIN_DUST.id, "white_fountain", "white_fountain_dust")
        reg(MaterialType.DRAGON_BREATH_DUST.id, "dragon_breath", "dragon_breath_dust")
        reg(MaterialType.POLYACRYLIC.id, "polyacrylic", "poly_acrylic", "sap", "superabsorbent", "diaper_powder", "sodium_polyacrylate")
        reg(MaterialType.URANIUM.id, "uranium", "uranium_235", "u235")
        reg(MaterialType.PLUTONIUM.id, "plutonium", "plutonium_239", "pu239")
        reg(MaterialType.RADIUM.id, "radium", "radium_226", "ra226")
        reg(MaterialType.KEROSENE.id, "kerosene", "rp1", "rp_1")
        reg(MaterialType.PETROL.id, "petrol", "gasoline")
        reg(MaterialType.CRUDE_OIL.id, "crude_oil", "crude")
        reg(MaterialType.DIESEL.id, "diesel")
        reg(MaterialType.BUNKER_OIL.id, "bunker_oil", "bunker_heavy_oil", "heavy_oil")
        reg(MaterialType.NAPALM.id, "napalm", "napalm_gel")
        reg(MaterialType.JET_FUEL.id, "jet_fuel", "jet_a1", "jet_a1_fuel")
        reg(MaterialType.MINERAL_OIL.id, "mineral_oil")
        reg(MaterialType.SILICONE_OIL.id, "silicone_oil", "pdms")
        reg(MaterialType.TURPENTINE.id, "pine_turpentine", "turpentine")
        reg(MaterialType.MOTOR_OIL.id, "synthetic_oil", "synthetic_motor_oil", "motor_oil")
        reg(MaterialType.BIODIESEL.id, "biodiesel")
        reg(MaterialType.AVGAS.id, "avgas", "avgas_100ll")
        reg(MaterialType.METHANOL.id, "methanol")
        reg(MaterialType.ETHANOL.id, "ethanol")
        reg(MaterialType.ACETONE.id, "acetone")
        reg(MaterialType.HYDRAZINE.id, "hydrazine", "n2h4")
        reg(MaterialType.NITROMETHANE.id, "nitromethane", "nitro")
        reg(MaterialType.LIQUID_METHANE.id, "liquid_methane", "lch4")
        reg(MaterialType.LIQUID_PROPANE.id, "liquid_propane", "propane")
        reg(MaterialType.HYDROX.id, "hydrox", "lh2_lox")
        reg(MaterialType.LOX.id, "lox", "liquid_oxygen", "o2")
        reg(MaterialType.PEROXIDE.id, "peroxide", "h2o2", "h2o2_propellant", "hydrogen_peroxide")
        reg(MaterialType.NITRIC_ACID.id, "nitric_acid", "hno3")
        reg(MaterialType.SULFURIC_ACID.id, "sulfuric_acid", "sulphuric_acid", "h2so4")
        reg(MaterialType.HYDROCHLORIC_ACID.id, "hydrochloric_acid", "hcl", "muriatic_acid")
        reg(MaterialType.CITRIC_ACID.id, "citric_acid", "lemon_acid", "c6h8o7")
        reg(MaterialType.CLAY.id, "clay", "potter_clay", "terracotta_clay")
        reg(MaterialType.SALT.id, "salt", "nacl", "table_salt", "halite")
        reg(MaterialType.CHALK.id, "chalk", "caco3", "calcium_carbonate", "limestone_powder")
        reg(MaterialType.TREE_SAP.id, "tree_sap", "pine_sap", "amber_sap", "resin", "tree_resin")
        reg(MaterialType.SOIL.id, "soil", "topsoil", "dirt", "earth", "humus", "garden_soil")
        reg(MaterialType.MUD.id, "mud", "wet_mud", "sludge")
        reg(MaterialType.SNOW.id, "snow", "powder_snow", "snowflakes")
        reg(MaterialType.HONEY.id, "honey", "wild_honey", "nectar", "syrup")
        reg(MaterialType.WATER.id, "water", "h2o")
        reg(MaterialType.HEAVY_BRINE.id, "heavy_brine", "brine", "salt_water")
        reg(MaterialType.GLYCERIN.id, "glycerin", "glycerol")
        reg(MaterialType.MERCURY.id, "mercury", "liquid_mercury", "hg")
        reg(MaterialType.LIQUID_GALLIUM.id, "liquid_gallium", "gallium_liquid")
        reg(MaterialType.SOLID_GALLIUM.id, "solid_gallium", "gallium")
        reg(MaterialType.LIQUID_NITROGEN.id, "ln2", "liquid_nitrogen", "n2")
        reg(MaterialType.SUPERFLUID_HE.id, "superfluid_helium", "helium", "he_ii")
        reg(MaterialType.LAVA.id, "lava", "magma")
        reg(MaterialType.FIRE.id, "fire", "flame")
        reg(MaterialType.BLUE_FLAME.id, "blue_flame", "blue_plasma_flame")
        reg(MaterialType.CHEMICAL_FLAME.id, "chemical_flame", "emerald_flame", "emerald_chem_flame")
        reg(MaterialType.SPARK.id, "spark", "spark_ember")
        reg(MaterialType.TORCH.id, "torch", "igniter_torch", "igniter")
        reg(MaterialType.CONCRETE.id, "concrete", "solid_concrete")
        reg(MaterialType.BRICK.id, "brick", "brick_wall", "wall")
        reg(MaterialType.INDESTRUCTIBLE.id, "indestructible")
        reg(MaterialType.PLANK.id, "plank", "wood", "wood_plank")
        reg(MaterialType.EXPLODER.id, "exploder", "exploder_block")
        reg(MaterialType.BASALT.id, "basalt", "basalt_wall")
        reg(MaterialType.OBSIDIAN.id, "obsidian")
        reg(MaterialType.STEEL.id, "steel", "steel_conductor")
        reg(MaterialType.COPPER_WALL.id, "copper_wall", "copper_pipe", "copper_pipe_wall")
        reg(MaterialType.GLASS.id, "glass", "lab_glass")
        reg(MaterialType.CERAMIC.id, "ceramic", "thermal_ceramic")
        reg(MaterialType.ICE.id, "ice")
        reg(MaterialType.LEAD.id, "lead", "lead_shield", "pb")
        reg(MaterialType.SOLID_GOLD.id, "solid_gold", "gold", "au")
        reg(MaterialType.DRY_ICE.id, "dry_ice", "co2")
        reg(MaterialType.PARAFFIN_WAX.id, "paraffin_wax", "wax", "paraffin")
        reg(MaterialType.VULCANIZED_RUBBER.id, "rubber_block", "rubber", "vulcanized_rubber")
        reg(MaterialType.MIXER.id, "mixer", "mixer_bucket")
        reg(MaterialType.MIXER_ROTOR.id, "mixer_rotor", "mixer_impeller", "impeller")
        reg(MaterialType.MIXER_WALL.id, "mixer_wall", "mixer_housing")
        reg(MaterialType.WIRE.id, "wire", "copper_wire", "cu_wire")
        reg(MaterialType.BATTERY.id, "battery", "power_cell", "cell")
        reg(MaterialType.SWITCH.id, "switch", "power_switch", "relay")
        reg(MaterialType.ARC_COIL.id, "arc_coil", "tesla_coil", "tesla_arc_coil")
        reg(MaterialType.E_HEATER.id, "e_heater", "electric_heater", "heater")
        reg(MaterialType.CRYO_COOLER.id, "cryo_cooler", "peltier_cooler", "cooler")
        reg(MaterialType.TURBO_PUMP.id, "turbo_pump", "pump", "jet_pump")
        reg(MaterialType.GRINDER.id, "grinder", "rotary_crusher", "crusher")
        reg(MaterialType.CONVEYOR_R.id, "conveyor_r", "conveyor_right", "conveyor")
        reg(MaterialType.CONVEYOR_L.id, "conveyor_l", "conveyor_left")
        reg(MaterialType.VACUUM_FAN.id, "vacuum_fan", "updraft_blower", "blower", "fan")
        reg(MaterialType.CENTRIFUGE.id, "centrifuge", "separator", "hydrocyclone")
        reg(MaterialType.SOLAR_CELL.id, "solar_cell", "solar_generator", "pv_cell", "solar")
        reg(MaterialType.BATTERY_POS.id, "battery_pos", "battery_plus", "pos_pole")
        reg(MaterialType.BATTERY_NEG.id, "battery_neg", "battery_minus", "neg_pole")
        reg(MaterialType.DYNAMITE.id, "dynamite", "tnt", "dynamite_bomb", "bomb")
        reg(MaterialType.T_REX.id, "t_rex", "trex", "robot_trex", "dinosaur")
        reg(MaterialType.CHICKEN.id, "chicken", "hen", "bird")
        return m
    }

    fun canonicalScriptKey(mat: MaterialType): String = when (mat) {
        MaterialType.PEROXIDE -> "h2o2"
        MaterialType.ALUMINUM_DUST -> "aluminium_dust"
        MaterialType.SOLID_ALUMINUM -> "solid_aluminium"
        MaterialType.SMOKE_FLARE -> "smoke_flare"
        MaterialType.CRIMSON_FLARE_DUST -> "crimson_flare"
        MaterialType.WHITE_FOUNTAIN_DUST -> "white_fountain"
        MaterialType.DRAGON_BREATH_DUST -> "dragon_breath"
        MaterialType.LIQUID_NITROGEN -> "ln2"
        MaterialType.SUPERFLUID_HE -> "superfluid_helium"
        MaterialType.VULCANIZED_RUBBER -> "rubber"
        else -> mat.name.lowercase(Locale.US)
    }

    private val prioritySuggestionOrder: List<String> = listOf(
        "h2o2", "sulfuric_acid", "nitric_acid", "hydrochloric_acid", "citric_acid",
        "water", "kerosene", "ethanol", "petrol", "diesel", "hydrazine", "lox",
        "charcoal_dust", "smoke_flare", "blast_powder", "flash_powder", "aluminium_dust",
        "oxidiser_salt", "titanium_powder", "thermite", "honey", "soil", "snow",
        "glass", "ceramic", "solid_gold", "solid_sodium", "solid_potassium", "concrete", "exploder"
    )

    private val aliasesByMaterialId: Map<Byte, List<String>> by lazy {
        aliasMap.entries.groupBy({ it.value }, { it.key })
    }

    fun materialKeySuggestions(
        query: String,
        kindFilter: ScriptBlockKind? = null,
        limit: Int = 12
    ): List<ScriptMaterialHint> {
        val cleanedQuery = normKey(query)
        val candidates = ArrayList<ScriptMaterialHint>(MaterialType.entries.size)

        MaterialType.entries.forEach { mat ->
            if (mat == MaterialType.EMPTY || mat.isCustomSlot) return@forEach
            val phase = mat.phase
            val matchesKind = when (kindFilter) {
                ScriptBlockKind.POWDER -> phase == PhaseState.POWDER
                ScriptBlockKind.FLUID_MIX, ScriptBlockKind.FLUID -> phase == PhaseState.LIQUID
                ScriptBlockKind.TAP -> phase == PhaseState.LIQUID || phase == PhaseState.POWDER
                ScriptBlockKind.SOLID -> phase == PhaseState.SOLID
                ScriptBlockKind.SCENE, null -> true
            }
            if (matchesKind) {
                candidates += ScriptMaterialHint(
                    key = canonicalScriptKey(mat),
                    materialId = mat.id,
                    displayName = mat.displayName.substringBefore(" ("),
                    phase = phase
                )
            }
        }

        val includeCustomLiquids = kindFilter == null ||
            kindFilter == ScriptBlockKind.FLUID_MIX ||
            kindFilter == ScriptBlockKind.FLUID ||
            kindFilter == ScriptBlockKind.TAP ||
            kindFilter == ScriptBlockKind.SCENE
        if (includeCustomLiquids) {
            CustomFuelRegistry.getAllSpecs().forEach { spec ->
                val specKey = normKey(spec.name).ifEmpty { "custom_fluid_${spec.slotId}" }
                candidates += ScriptMaterialHint(
                    key = specKey,
                    materialId = spec.slotId,
                    displayName = spec.name,
                    phase = PhaseState.LIQUID
                )
            }
        }

        if (cleanedQuery.isEmpty()) {
            val priorityIndex = prioritySuggestionOrder.withIndex().associate { it.value to it.index }
            return candidates
                .sortedWith(
                    compareBy<ScriptMaterialHint>(
                        { priorityIndex[it.key] ?: Int.MAX_VALUE },
                        { it.key }
                    )
                )
                .take(limit)
        }

        val scored = candidates.mapNotNull { hint ->
            val keyLower = hint.key.lowercase(Locale.US)
            val dispNorm = normKey(hint.displayName)
            val aliases = aliasesByMaterialId[hint.materialId].orEmpty()
            val score = when {
                keyLower == cleanedQuery -> 0
                aliases.any { it == cleanedQuery } -> 1
                keyLower.startsWith(cleanedQuery) -> 2
                dispNorm.startsWith(cleanedQuery) -> 3
                aliases.any { it.startsWith(cleanedQuery) } -> 4
                keyLower.contains(cleanedQuery) -> 5
                dispNorm.contains(cleanedQuery) -> 6
                aliases.any { it.contains(cleanedQuery) } -> 7
                else -> return@mapNotNull null
            }
            score to hint
        }

        return scored
            .sortedWith(compareBy<Pair<Int, ScriptMaterialHint>>({ it.first }, { it.second.key }))
            .map { it.second }
            .take(limit)
    }

    fun resolveMaterialId(rawKey: String): Byte? {
        val cleaned = normKey(rawKey)
        if (cleaned.isEmpty()) return null
        aliasMap[cleaned]?.let { return it }
        CustomFuelRegistry.getAllSpecs().firstOrNull { spec ->
            normKey(spec.name) == cleaned || normKey(spec.formula) == cleaned
        }?.let { return it.slotId }
        return null
    }

    fun parseHexColor(raw: String): Int? {
        val clean = raw.trim().removePrefix("#").removePrefix("0x").removePrefix("0X")
        return when (clean.length) {
            6 -> {
                val rgb = clean.toLongOrNull(16) ?: return null
                (0xFF000000L or rgb).toInt()
            }
            8 -> {
                val argb = clean.toLongOrNull(16) ?: return null
                argb.toInt()
            }
            else -> null
        }
    }

    fun brightenColor(argb: Int): Int {
        val a = (argb ushr 24) and 0xFF
        val r = ((argb ushr 16) and 0xFF)
        val g = ((argb ushr 8) and 0xFF)
        val b = (argb and 0xFF)
        val nr = (r + ((255 - r) * 0.42f)).roundToInt().coerceIn(0, 255)
        val ng = (g + ((255 - g) * 0.42f)).roundToInt().coerceIn(0, 255)
        val nb = (b + ((255 - b) * 0.42f)).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (nr shl 16) or (ng shl 8) or nb
    }

    private fun stripInlineComment(line: String): String {
        var inParens = false
        for (i in 0 until line.length - 1) {
            val c = line[i]
            if (c == '(') inParens = true
            else if (c == ')') inParens = false
            else if (!inParens && c == '/' && line[i + 1] == '/') {
                return line.substring(0, i)
            }
        }
        return line
    }

    private fun parseBool(raw: String): Boolean? = when (raw.trim().lowercase(Locale.US)) {
        "true", "yes", "1", "on" -> true
        "false", "no", "0", "off" -> false
        else -> null
    }

    private fun parseFlameStyle(raw: String): Byte? {
        val trimmed = raw.trim().lowercase(Locale.US)
        trimmed.toIntOrNull()?.let { return it.coerceIn(0, 8).toByte() }
        return when (trimmed) {
            "amber", "orange" -> 0
            "blue" -> 1
            "magenta", "purple" -> 2
            "cyan", "cyan_white", "white_cyan" -> 3
            "crimson", "red" -> 4
            "blue_gold", "gold_blue" -> 5
            "yellow", "yellow_white", "gold" -> 6
            "white", "white_flash" -> 7
            "emerald", "green" -> 8
            else -> null
        }
    }

    private fun parseMiscibility(raw: String): MiscibilityGroup? = when (raw.trim().lowercase(Locale.US)) {
        "hydrocarbon", "oil", "oils" -> MiscibilityGroup.HYDROCARBON
        "aqueous", "water" -> MiscibilityGroup.AQUEOUS
        "amphiphilic", "universal", "both" -> MiscibilityGroup.AMPHIPHILIC
        "metal" -> MiscibilityGroup.METAL
        "none", "immiscible" -> MiscibilityGroup.NONE
        else -> null
    }

    private fun parseTypKind(raw: String): ScriptBlockKind? {
        val afterTyp = raw.trim().removePrefix("@typ.").trimEnd('.').trim().lowercase(Locale.US)
        return when (afterTyp) {
            "powder", "powdermix", "powders" -> ScriptBlockKind.POWDER
            "fluidmix", "fluid_mix", "fluidmixing", "fluid_mixing", "autopour", "liquidmix", "mix" -> ScriptBlockKind.FLUID_MIX
            "fluid", "liquid", "fuel", "customfluid", "oil" -> ScriptBlockKind.FLUID
            "tap", "valve", "emitter" -> ScriptBlockKind.TAP
            "solid", "block", "wall" -> ScriptBlockKind.SOLID
            "scene" -> ScriptBlockKind.SCENE
            else -> null
        }
    }

    fun parse(scriptText: String): ParsedFluidesScriptResult {
        val diagnostics = mutableListOf<ScriptDiagnostic>()
        val blocks = mutableListOf<ParsedFluidesBlock>()

        val rawLines = scriptText.lines()
        val logicalStatements = mutableListOf<Pair<Int, String>>()

        var i = 0
        while (i < rawLines.size) {
            val cleaned = stripInlineComment(rawLines[i]).trim()
            if (cleaned.isEmpty()) {
                i++
                continue
            }
            val startLine = i + 1
            if (cleaned.contains("@maker{") && !cleaned.contains("}")) {
                val sb = StringBuilder(cleaned)
                var j = i + 1
                while (j < rawLines.size) {
                    val nextClean = stripInlineComment(rawLines[j]).trim()
                    if (nextClean.isNotEmpty()) {
                        sb.append(' ').append(nextClean)
                        if (nextClean.contains("}")) {
                            break
                        }
                    }
                    j++
                }
                logicalStatements += startLine to sb.toString()
                i = j + 1
            } else {
                logicalStatements += startLine to cleaned
                i++
            }
        }

        var current: MutableBlock? = null

        fun finalizeBlock(endLine: Int, missingCloseTag: Boolean) {
            val blk = current ?: return
            current = null
            if (missingCloseTag) {
                diagnostics += ScriptDiagnostic(
                    line = endLine,
                    severity = ScriptDiagnosticSeverity.WARNING,
                    message = "Block @typ.${blk.kind.label} opened on line ${blk.startLine} is missing '@.fluides' terminator (auto-closed)."
                )
            }
            blocks += blk.toParsed()
        }

        for ((lineNo, stmt) in logicalStatements) {
            when {
                stmt.startsWith("@typ.", ignoreCase = true) -> {
                    if (current != null) {
                        finalizeBlock(lineNo, missingCloseTag = true)
                    }
                    val kind = parseTypKind(stmt)
                    if (kind == null) {
                        diagnostics += ScriptDiagnostic(
                            line = lineNo,
                            severity = ScriptDiagnosticSeverity.ERROR,
                            message = "Unknown block type '$stmt'. Use @typ.Powder., @typ.FluidMix., @typ.Fluid., @typ.Tap., or @typ.Solid."
                        )
                    } else {
                        current = MutableBlock(kind, lineNo)
                    }
                }
                stmt.equals("@.fluides", ignoreCase = true) -> {
                    if (current == null) {
                        diagnostics += ScriptDiagnostic(
                            line = lineNo,
                            severity = ScriptDiagnosticSeverity.WARNING,
                            message = "Unexpected '@.fluides' without an open @typ.<Type>. block."
                        )
                    } else {
                        finalizeBlock(lineNo, missingCloseTag = false)
                    }
                }
                stmt.startsWith("@maker", ignoreCase = true) -> {
                    val blk = current
                    if (blk == null) {
                        diagnostics += ScriptDiagnostic(
                            line = lineNo,
                            severity = ScriptDiagnosticSeverity.ERROR,
                            message = "@maker{...} must appear inside a @typ.<Type>. ... @.fluides block."
                        )
                        continue
                    }
                    val openIdx = stmt.indexOf('{')
                    val closeIdx = stmt.lastIndexOf('}')
                    if (openIdx < 0 || closeIdx <= openIdx) {
                        diagnostics += ScriptDiagnostic(
                            line = lineNo,
                            severity = ScriptDiagnosticSeverity.ERROR,
                            message = "Malformed @maker block — expected @maker{item(qty), ...}% or g."
                        )
                        continue
                    }
                    val inner = stmt.substring(openIdx + 1, closeIdx)
                    val unitRaw = stmt.substring(closeIdx + 1).trim().lowercase(Locale.US)
                    blk.unit = when (unitRaw) {
                        "", "%" -> ScriptAmountUnit.PERCENT
                        "g", "gr", "gram", "grams" -> ScriptAmountUnit.GRAMS
                        "ml" -> ScriptAmountUnit.MILLILITERS
                        "l", "liter", "liters" -> ScriptAmountUnit.LITERS
                        else -> {
                            diagnostics += ScriptDiagnostic(
                                line = lineNo,
                                severity = ScriptDiagnosticSeverity.WARNING,
                                message = "Unknown unit '$unitRaw' after @maker{...}; defaulting to '%'."
                            )
                            ScriptAmountUnit.PERCENT
                        }
                    }

                    val parts = inner.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    if (parts.isEmpty()) {
                        diagnostics += ScriptDiagnostic(
                            line = lineNo,
                            severity = ScriptDiagnosticSeverity.ERROR,
                            message = "@maker{...} cannot be empty."
                        )
                    }
                    val entryRegex = Regex("^([A-Za-z0-9_\\- ]+)\\s*(?:\\(\\s*(\\d+)\\s*\\))?$")
                    for (part in parts) {
                        val match = entryRegex.matchEntire(part)
                        if (match == null) {
                            diagnostics += ScriptDiagnostic(
                                line = lineNo,
                                severity = ScriptDiagnosticSeverity.ERROR,
                                message = "Invalid ingredient syntax '$part'. Use item(amount) e.g. aluminium_dust(45)."
                            )
                            continue
                        }
                        val key = match.groupValues[1].trim()
                        val qty = match.groupValues[2].toIntOrNull() ?: 1
                        if (qty <= 0) {
                            diagnostics += ScriptDiagnostic(
                                line = lineNo,
                                severity = ScriptDiagnosticSeverity.ERROR,
                                message = "Quantity for '$key' must be greater than 0."
                            )
                            continue
                        }
                        val resolvedId = resolveMaterialId(key)
                        if (resolvedId == null) {
                            diagnostics += ScriptDiagnostic(
                                line = lineNo,
                                severity = ScriptDiagnosticSeverity.ERROR,
                                message = "Unknown material '$key'. Check spelling or see Help Guide for script keys."
                            )
                            continue
                        }
                        if (blk.kind == ScriptBlockKind.POWDER && MaterialCatalog.phase(resolvedId) != PhaseState.POWDER) {
                            diagnostics += ScriptDiagnostic(
                                line = lineNo,
                                severity = ScriptDiagnosticSeverity.ERROR,
                                message = "'$key' (${MaterialCatalog.displayName(resolvedId)}) is not a dry powder for @typ.Powder."
                            )
                            continue
                        }
                        if (blk.kind == ScriptBlockKind.FLUID_MIX && MaterialCatalog.phase(resolvedId) != PhaseState.LIQUID) {
                            diagnostics += ScriptDiagnostic(
                                line = lineNo,
                                severity = ScriptDiagnosticSeverity.ERROR,
                                message = "'$key' (${MaterialCatalog.displayName(resolvedId)}) is not a pourable liquid for @typ.FluidMix."
                            )
                            continue
                        }
                        blk.ingredients += ScriptIngredientEntry(key, resolvedId, qty)
                    }
                }
                stmt.startsWith("@") -> {
                    val blk = current
                    if (blk == null) {
                        diagnostics += ScriptDiagnostic(
                            line = lineNo,
                            severity = ScriptDiagnosticSeverity.ERROR,
                            message = "Directive '$stmt' must be placed inside a @typ.<Type>. ... @.fluides block."
                        )
                        continue
                    }
                    val colonIdx = stmt.indexOf(':')
                    if (colonIdx <= 1) {
                        diagnostics += ScriptDiagnostic(
                            line = lineNo,
                            severity = ScriptDiagnosticSeverity.ERROR,
                            message = "Expected '@key:value' syntax on '$stmt'."
                        )
                        continue
                    }
                    val key = stmt.substring(1, colonIdx).trim().lowercase(Locale.US)
                    val rawVal = stmt.substring(colonIdx + 1).trim()
                    val unwrapped = if (rawVal.startsWith("(") && rawVal.endsWith(")") && rawVal.length >= 2) {
                        rawVal.substring(1, rawVal.length - 1).trim()
                    } else {
                        rawVal
                    }
                    when (key) {
                        "name" -> blk.name = unwrapped.take(28)
                        "formula" -> blk.formula = unwrapped.take(12)
                        "color" -> {
                            val parsed = parseHexColor(unwrapped)
                            if (parsed == null) {
                                diagnostics += ScriptDiagnostic(
                                    line = lineNo,
                                    severity = ScriptDiagnosticSeverity.ERROR,
                                    message = "Invalid hex color '$unwrapped'. Expected #RRGGBB or #AARRGGBB."
                                )
                            } else {
                                blk.colorArgb = parsed
                            }
                        }
                        "accent" -> {
                            val parsed = parseHexColor(unwrapped)
                            if (parsed == null) {
                                diagnostics += ScriptDiagnostic(
                                    line = lineNo,
                                    severity = ScriptDiagnosticSeverity.ERROR,
                                    message = "Invalid accent hex color '$unwrapped'."
                                )
                            } else {
                                blk.accentArgb = parsed
                            }
                        }
                        "flameability", "flammability" -> {
                            val parts = unwrapped.split('/', ':')
                            val xx = parts.getOrNull(0)?.trim()?.toIntOrNull()
                            val yy = parts.getOrNull(1)?.trim()?.toIntOrNull()
                            if (xx == null || yy == null) {
                                diagnostics += ScriptDiagnostic(
                                    line = lineNo,
                                    severity = ScriptDiagnosticSeverity.ERROR,
                                    message = "Invalid @flameability '$unwrapped'. Expected XX/YY (e.g. 18/25)."
                                )
                            } else {
                                blk.flameabilityXX = xx.coerceIn(1, 99)
                                blk.flameabilityYY = yy.coerceIn(1, 99)
                                blk.flammable = true
                            }
                        }
                        "flammable" -> blk.flammable = parseBool(unwrapped)
                        "density" -> blk.density = unwrapped.toFloatOrNull()?.coerceIn(0.12f, 19.8f)
                        "viscosity" -> blk.viscosity = unwrapped.toIntOrNull()?.coerceIn(1, 10)
                        "boil", "boiling", "boil_temp" -> blk.boilingPointC = unwrapped.toFloatOrNull()?.coerceIn(-220f, 1400f)
                        "freeze", "freezing", "freeze_temp" -> blk.freezingPointC = unwrapped.toFloatOrNull()?.coerceIn(-270f, 500f)
                        "flash", "flash_point" -> blk.flashPointC = unwrapped.toFloatOrNull()?.coerceIn(-260f, 800f)
                        "ignite", "auto_ignition", "autoignite" -> blk.autoIgnitionC = unwrapped.toFloatOrNull()?.coerceIn(-50f, 1100f)
                        "burn_temp", "combustion_temp", "flame_temp" -> blk.burnTempC = unwrapped.toFloatOrNull()?.coerceIn(500f, 3200f)
                        "temp", "temperature" -> blk.defaultTempC = unwrapped.toFloatOrNull()?.coerceIn(-269f, 2500f)
                        "heat_cap", "specific_heat", "cp" -> blk.specificHeat = unwrapped.toFloatOrNull()?.coerceIn(0.1f, 6.0f)
                        "cond", "conductivity" -> blk.thermalConductivity = unwrapped.toFloatOrNull()?.coerceIn(0.01f, 0.99f)
                        "flame_color" -> {
                            val st = parseFlameStyle(unwrapped)
                            if (st == null) {
                                diagnostics += ScriptDiagnostic(lineNo, ScriptDiagnosticSeverity.WARNING, "Unknown flame_color '$unwrapped'.")
                            } else blk.flameColorStyle = st
                        }
                        "miscibility", "mix" -> {
                            val misc = parseMiscibility(unwrapped)
                            if (misc == null) {
                                diagnostics += ScriptDiagnostic(lineNo, ScriptDiagnosticSeverity.WARNING, "Unknown miscibility '$unwrapped'.")
                            } else blk.miscibility = misc
                        }
                        "oxidiser", "oxidizer" -> blk.isOxidizer = parseBool(unwrapped)
                        "smoke" -> blk.producesSmoke = parseBool(unwrapped)
                        "propellant", "rocket" -> blk.isRocketPropellant = parseBool(unwrapped)
                        "base" -> {
                            val baseId = resolveMaterialId(unwrapped)
                            if (baseId == null) {
                                diagnostics += ScriptDiagnostic(lineNo, ScriptDiagnosticSeverity.ERROR, "Unknown @base material '$unwrapped'.")
                            } else {
                                blk.baseMaterialId = baseId
                            }
                        }
                        "mode" -> blk.mode = unwrapped.lowercase(Locale.US)
                        "craft" -> blk.craftOnMix = parseBool(unwrapped)
                        "save" -> blk.saveItem = parseBool(unwrapped)
                        "spawn" -> blk.spawnNow = parseBool(unwrapped)
                        "amount", "grains", "volume" -> {
                            val amtMatch = Regex("^(\\d+)\\s*(l|liter|liters|ml|g|gr|gram|grams)?$", RegexOption.IGNORE_CASE)
                                .matchEntire(unwrapped)
                            if (amtMatch == null) {
                                diagnostics += ScriptDiagnostic(
                                    line = lineNo,
                                    severity = ScriptDiagnosticSeverity.ERROR,
                                    message = "Invalid @$key '$unwrapped'. Expected number with optional L, ml, or g (e.g. 45L, 24000, or 320g)."
                                )
                            } else {
                                val rawNum = amtMatch.groupValues[1].toLongOrNull() ?: 1L
                                val unitSuffix = amtMatch.groupValues[2].lowercase(Locale.US)
                                val scaled = when (unitSuffix) {
                                    "l", "liter", "liters" -> rawNum * 1000L
                                    else -> rawNum
                                }
                                blk.amount = scaled.coerceIn(1L, 120000L).toInt()
                            }
                        }
                        "pos", "position" -> {
                            val coords = unwrapped.split(',').map { it.trim().toIntOrNull() }
                            if (coords.size != 2 || coords[0] == null || coords[1] == null) {
                                diagnostics += ScriptDiagnostic(lineNo, ScriptDiagnosticSeverity.ERROR, "Invalid @pos '$rawVal'. Expected @pos:(x,y).")
                            } else {
                                blk.posX = coords[0]!!.coerceIn(0, FluidEngine.GRID_WIDTH - 1)
                                blk.posY = coords[1]!!.coerceIn(0, FluidEngine.GRID_HEIGHT - 1)
                            }
                        }
                        "radius" -> blk.radius = unwrapped.toIntOrNull()?.coerceIn(0, 30)
                        "power", "explosiveness" -> blk.power = unwrapped.toIntOrNull()?.coerceIn(1, 10)
                        "sensitivity" -> blk.sensitivity = unwrapped.toIntOrNull()?.coerceIn(1, 10)
                        else -> diagnostics += ScriptDiagnostic(
                            line = lineNo,
                            severity = ScriptDiagnosticSeverity.WARNING,
                            message = "Unknown tag '@$key' (ignored)."
                        )
                    }
                }
                else -> {
                    diagnostics += ScriptDiagnostic(
                        line = lineNo,
                        severity = ScriptDiagnosticSeverity.ERROR,
                        message = "Unexpected text '$stmt'. Directives must begin with '@'."
                    )
                }
            }
        }

        if (current != null) {
            finalizeBlock(rawLines.size.coerceAtLeast(1), missingCloseTag = true)
        }

        if (blocks.isEmpty() && diagnostics.none { it.severity == ScriptDiagnosticSeverity.ERROR }) {
            diagnostics += ScriptDiagnostic(
                line = 1,
                severity = ScriptDiagnosticSeverity.ERROR,
                message = "No '@typ.<Type>.' script block found."
            )
        }

        return ParsedFluidesScriptResult(blocks = blocks, diagnostics = diagnostics)
    }

    private class MutableBlock(
        val kind: ScriptBlockKind,
        val startLine: Int
    ) {
        var name: String? = null
        var formula: String? = null
        var colorArgb: Int? = null
        var accentArgb: Int? = null
        var flameabilityXX: Int? = null
        var flameabilityYY: Int? = null
        var flammable: Boolean? = null
        var density: Float? = null
        var viscosity: Int? = null
        var boilingPointC: Float? = null
        var freezingPointC: Float? = null
        var flashPointC: Float? = null
        var autoIgnitionC: Float? = null
        var burnTempC: Float? = null
        var defaultTempC: Float? = null
        var specificHeat: Float? = null
        var thermalConductivity: Float? = null
        var flameColorStyle: Byte? = null
        var miscibility: MiscibilityGroup? = null
        var isOxidizer: Boolean? = null
        var producesSmoke: Boolean? = null
        var isRocketPropellant: Boolean? = null
        var baseMaterialId: Byte? = null
        var mode: String? = null
        var craftOnMix: Boolean? = null
        var saveItem: Boolean? = null
        var spawnNow: Boolean? = null
        var amount: Int? = null
        var posX: Int? = null
        var posY: Int? = null
        var radius: Int? = null
        var power: Int? = null
        var sensitivity: Int? = null
        var unit: ScriptAmountUnit = ScriptAmountUnit.PERCENT
        val ingredients = mutableListOf<ScriptIngredientEntry>()

        fun toParsed() = ParsedFluidesBlock(
            kind = kind,
            startLine = startLine,
            name = name,
            formula = formula,
            colorArgb = colorArgb,
            accentArgb = accentArgb,
            flameabilityXX = flameabilityXX,
            flameabilityYY = flameabilityYY,
            flammable = flammable,
            density = density,
            viscosity = viscosity,
            boilingPointC = boilingPointC,
            freezingPointC = freezingPointC,
            flashPointC = flashPointC,
            autoIgnitionC = autoIgnitionC,
            burnTempC = burnTempC,
            defaultTempC = defaultTempC,
            specificHeat = specificHeat,
            thermalConductivity = thermalConductivity,
            flameColorStyle = flameColorStyle,
            miscibility = miscibility,
            isOxidizer = isOxidizer,
            producesSmoke = producesSmoke,
            isRocketPropellant = isRocketPropellant,
            baseMaterialId = baseMaterialId,
            mode = mode,
            craftOnMix = craftOnMix,
            saveItem = saveItem,
            spawnNow = spawnNow,
            amount = amount,
            posX = posX,
            posY = posY,
            radius = radius,
            power = power,
            sensitivity = sensitivity,
            unit = unit,
            ingredients = ingredients.toList()
        )
    }
}
