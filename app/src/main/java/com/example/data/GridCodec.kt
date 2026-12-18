package com.example.data

import android.content.Context
import android.util.Base64
import com.example.simulation.BlockConfigRegistry
import com.example.simulation.CanvasSizeScale
import com.example.simulation.CustomFuelRegistry
import com.example.simulation.CustomFuelSpec
import com.example.simulation.FluidEngine
import com.example.simulation.MaterialCatalog
import com.example.simulation.MaterialType
import com.example.simulation.MiscibilityGroup
import com.example.simulation.PhaseState
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.min

enum class PresetScenario(val title: String, val subtitle: String) {
    BLANK("Blank Chamber", "Empty 2D thermodynamic sandbox ready for your own design."),
    ROCKET_NOZZLE("Rocket Engine Nozzle", "Kerosene (RP-1) + LOX thruster with basalt nozzle & igniter."),
    DENSITY_COLUMN("Hydrocarbon Density Tower", "Layered Mercury, Water, Crude, Diesel, Kerosene, Methanol, Petrol & Propane."),
    VOLCANO_CRYO("Magma vs. Cryo Boiler", "1,150°C Lava separated by Steel conductor from Water & Kerosene."),
    HYPERGOLIC_TANK("Hypergolic Propellant Lab", "Hydrazine & Nitric Acid separated by thin glass walls."),
    POWDER_CRAFT_LAB("Powder & Spark Lab", "Chambers of Sand, Aluminum, Magnesium, Sulfur, Charcoal, Blast & Sparkler Dust.")
}

data class DecodedGrid(
    val types: ByteArray,
    val temps: FloatArray,
    val life: ByteArray
)

object GridCodec {

    fun encode(engine: FluidEngine): String {
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { gzip ->
            val dos = DataOutputStream(gzip)
            dos.writeInt(engine.size)
            dos.write(engine.types)
            dos.write(engine.life)
            for (i in 0 until engine.size) {
                val scaled = (engine.temps[i] * 10f).toInt().coerceIn(-30000, 32000)
                dos.writeShort(scaled)
            }
            dos.flush()
        }
        return base64EncodeNoWrap(baos.toByteArray())
    }

    private fun base64EncodeNoWrap(bytes: ByteArray): String = try {
        Base64.encodeToString(bytes, Base64.NO_WRAP)
    } catch (_: Throwable) {
        java.util.Base64.getEncoder().encodeToString(bytes)
    }

    private fun base64DecodeNoWrap(encoded: String): ByteArray = try {
        Base64.decode(encoded, Base64.NO_WRAP)
    } catch (_: Throwable) {
        java.util.Base64.getMimeDecoder().decode(encoded)
    }

    fun decode(
        base64: String,
        expectedSize: Int,
        srcWidth: Int = 0,
        srcHeight: Int = 0,
        dstWidth: Int = 0,
        dstHeight: Int = 0
    ): DecodedGrid? {
        if (base64.isBlank()) return null
        return try {
            val bytes = base64DecodeNoWrap(base64)
            GZIPInputStream(ByteArrayInputStream(bytes)).use { gzip ->
                val dis = DataInputStream(gzip)
                val size = dis.readInt()
                if (size <= 0 || size > 100_000) return null
                val rawTypes = ByteArray(size)
                val rawLife = ByteArray(size)
                val rawTemps = FloatArray(size)
                dis.readFully(rawTypes)
                dis.readFully(rawLife)
                for (i in 0 until size) {
                    rawTemps[i] = dis.readShort().toFloat() / 10f
                }
                if (size == expectedSize) {
                    DecodedGrid(rawTypes, rawTemps, rawLife)
                } else {
                    val (inferredSrcW, inferredSrcH) = CanvasSizeScale.inferDimsForCellCount(size)
                    val srcW = if (srcWidth > 0 && srcHeight > 0 && srcWidth * srcHeight == size) {
                        srcWidth
                    } else if (size == 108 * 176) {
                        108
                    } else if (inferredSrcW * inferredSrcH == size) {
                        inferredSrcW
                    } else {
                        FluidEngine.GRID_WIDTH
                    }
                    val srcH = if (srcW > 0) (size / srcW).coerceAtLeast(1) else 1

                    val (inferredDstW, inferredDstH) = CanvasSizeScale.inferDimsForCellCount(expectedSize)
                    val dstW = if (dstWidth > 0 && dstHeight > 0 && dstWidth * dstHeight == expectedSize) {
                        dstWidth
                    } else if (inferredDstW * inferredDstH == expectedSize) {
                        inferredDstW
                    } else {
                        FluidEngine.GRID_WIDTH
                    }
                    val dstH = (expectedSize / dstW).coerceAtLeast(1)
                    val types = ByteArray(expectedSize)
                    val temps = FloatArray(expectedSize) { 22f }
                    val life = ByteArray(expectedSize)
                    if (srcW * srcH == size && dstW * dstH == expectedSize) {
                        for (dy in 0 until dstH) {
                            val sy = (dy * srcH) / dstH
                            for (dx in 0 until dstW) {
                                val sx = (dx * srcW) / dstW
                                val sIdx = sy * srcW + sx
                                val dIdx = dy * dstW + dx
                                types[dIdx] = rawTypes[sIdx]
                                temps[dIdx] = rawTemps[sIdx]
                                life[dIdx] = rawLife[sIdx]
                            }
                        }
                    } else {
                        val copyCount = min(size, expectedSize)
                        System.arraycopy(rawTypes, 0, types, 0, copyCount)
                        System.arraycopy(rawTemps, 0, temps, 0, copyCount)
                        System.arraycopy(rawLife, 0, life, 0, copyCount)
                    }
                    DecodedGrid(types, temps, life)
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun decodeTypesRaw(
        base64: String,
        srcWidth: Int = 0,
        srcHeight: Int = 0
    ): Pair<ByteArray, Pair<Int, Int>>? {
        if (base64.isBlank()) return null
        return try {
            val bytes = base64DecodeNoWrap(base64)
            GZIPInputStream(ByteArrayInputStream(bytes)).use { gzip ->
                val dis = DataInputStream(gzip)
                val size = dis.readInt()
                if (size <= 0 || size > 100_000) return null
                val rawTypes = ByteArray(size)
                dis.readFully(rawTypes)
                val (inferredW, inferredH) = CanvasSizeScale.inferDimsForCellCount(size)
                val resolvedW = if (srcWidth > 0 && srcHeight > 0 && srcWidth * srcHeight == size) {
                    srcWidth
                } else if (inferredW * inferredH == size) {
                    inferredW
                } else {
                    FluidEngine.GRID_WIDTH
                }
                val resolvedH = if (resolvedW > 0) (size / resolvedW).coerceAtLeast(1) else 1
                rawTypes to (resolvedW to resolvedH)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun decodeTypesOnly(
        base64: String,
        expectedSize: Int,
        srcWidth: Int = 0,
        srcHeight: Int = 0,
        dstWidth: Int = 0,
        dstHeight: Int = 0
    ): ByteArray? {
        val (rawTypes, srcDims) = decodeTypesRaw(base64, srcWidth, srcHeight) ?: return null
        val size = rawTypes.size
        if (size == expectedSize) return rawTypes
        val (srcW, srcH) = srcDims
        val (inferredDstW, inferredDstH) = CanvasSizeScale.inferDimsForCellCount(expectedSize)
        val dstW = if (dstWidth > 0 && dstHeight > 0 && dstWidth * dstHeight == expectedSize) {
            dstWidth
        } else if (inferredDstW * inferredDstH == expectedSize) {
            inferredDstW
        } else {
            FluidEngine.GRID_WIDTH
        }
        val dstH = (expectedSize / dstW).coerceAtLeast(1)
        val types = ByteArray(expectedSize)
        if (srcW * srcH == size && dstW * dstH == expectedSize) {
            for (dy in 0 until dstH) {
                val sy = (dy * srcH) / dstH
                val sRow = sy * srcW
                val dRow = dy * dstW
                for (dx in 0 until dstW) {
                    val sx = (dx * srcW) / dstW
                    types[dRow + dx] = rawTypes[sRow + sx]
                }
            }
        } else {
            System.arraycopy(rawTypes, 0, types, 0, min(size, expectedSize))
        }
        return types
    }

    fun buildPreset(
        scenario: PresetScenario,
        width: Int = FluidEngine.GRID_WIDTH,
        height: Int = FluidEngine.GRID_HEIGHT
    ): FluidEngine {
        val engine = FluidEngine(width = width, height = height)
        val w = engine.width
        val h = engine.height

        fun sx(v: Int): Int = (v * w) / 108
        fun sy(v: Int): Int = (v * h) / 176

        fun fillRect(x0: Int, y0: Int, x1: Int, y1: Int, mat: MaterialType) {
            val preserveExistingSolids = mat.phase == PhaseState.LIQUID || mat.phase == PhaseState.POWDER
            for (y in sy(y0).coerceIn(0, h - 1)..sy(y1).coerceIn(0, h - 1)) {
                for (x in sx(x0).coerceIn(0, w - 1)..sx(x1).coerceIn(0, w - 1)) {
                    val idx = y * w + x
                    if (preserveExistingSolids && engine.types[idx] != MaterialType.EMPTY.id) continue
                    engine.types[idx] = mat.id
                    engine.temps[idx] = mat.defaultTempC
                    engine.life[idx] = if (mat.phase == PhaseState.LIQUID) 100 else ((x * 7 + y * 13) and 15).toByte()
                }
            }
        }

        when (scenario) {
            PresetScenario.BLANK -> Unit
            PresetScenario.ROCKET_NOZZLE -> {
                fillRect(20, 32, 23, 102, MaterialType.BASALT)
                fillRect(84, 32, 87, 102, MaterialType.BASALT)
                fillRect(20, 32, 87, 35, MaterialType.BASALT)
                for (step in 0..14) {
                    fillRect(24, 102 + step, 34 + step, 102 + step, MaterialType.BASALT)
                    fillRect(73 - step, 102 + step, 83, 102 + step, MaterialType.BASALT)
                }
                for (step in 0..14) {
                    fillRect(20, 117 + step, 48 - step, 117 + step, MaterialType.BASALT)
                    fillRect(59 + step, 117 + step, 87, 117 + step, MaterialType.BASALT)
                }
                fillRect(52, 36, 55, 72, MaterialType.STEEL)
                fillRect(26, 40, 50, 76, MaterialType.KEROSENE)
                fillRect(57, 40, 81, 76, MaterialType.LOX)
                fillRect(46, 109, 47, 112, MaterialType.TORCH)
                fillRect(60, 109, 61, 112, MaterialType.TORCH)
                fillRect(10, 160, 97, 165, MaterialType.STEEL)
            }
            PresetScenario.DENSITY_COLUMN -> {
                fillRect(24, 24, 26, 162, MaterialType.GLASS)
                fillRect(81, 24, 83, 162, MaterialType.GLASS)
                fillRect(24, 162, 83, 166, MaterialType.BASALT)
                fillRect(28, 150, 79, 160, MaterialType.MERCURY)
                fillRect(28, 130, 79, 149, MaterialType.WATER)
                fillRect(28, 114, 79, 129, MaterialType.CRUDE_OIL)
                fillRect(28, 98, 79, 113, MaterialType.DIESEL)
                fillRect(28, 82, 79, 97, MaterialType.KEROSENE)
                fillRect(28, 66, 79, 81, MaterialType.METHANOL)
                fillRect(28, 50, 79, 65, MaterialType.PETROL)
                fillRect(28, 36, 79, 49, MaterialType.LIQUID_PROPANE)
            }
            PresetScenario.VOLCANO_CRYO -> {
                fillRect(14, 64, 16, 156, MaterialType.BASALT)
                fillRect(91, 64, 93, 156, MaterialType.BASALT)
                fillRect(14, 156, 93, 160, MaterialType.BASALT)
                fillRect(52, 70, 55, 155, MaterialType.STEEL)
                fillRect(18, 108, 50, 154, MaterialType.LAVA)
                fillRect(28, 157, 40, 159, MaterialType.TORCH)
                fillRect(57, 114, 89, 154, MaterialType.WATER)
                fillRect(57, 94, 89, 112, MaterialType.KEROSENE)
            }
            PresetScenario.HYPERGOLIC_TANK -> {
                fillRect(18, 36, 20, 88, MaterialType.GLASS)
                fillRect(52, 36, 55, 88, MaterialType.GLASS)
                fillRect(87, 36, 89, 88, MaterialType.GLASS)
                fillRect(18, 88, 89, 90, MaterialType.GLASS)
                fillRect(21, 46, 51, 86, MaterialType.HYDRAZINE)
                fillRect(56, 46, 86, 86, MaterialType.NITRIC_ACID)
                fillRect(12, 152, 95, 156, MaterialType.STEEL)
                fillRect(12, 130, 14, 154, MaterialType.STEEL)
                fillRect(93, 130, 95, 154, MaterialType.STEEL)
            }
            PresetScenario.POWDER_CRAFT_LAB -> {
                // Basalt platform tray with 3 powder compartments
                fillRect(10, 148, 97, 152, MaterialType.BASALT)
                fillRect(10, 118, 12, 150, MaterialType.BASALT)
                fillRect(38, 122, 40, 150, MaterialType.BASALT)
                fillRect(67, 122, 69, 150, MaterialType.BASALT)
                fillRect(95, 118, 97, 150, MaterialType.BASALT)
                // Left tray: Sparkler Dust + Aluminum Dust
                fillRect(14, 136, 36, 147, MaterialType.SPARKLER_DUST)
                fillRect(14, 128, 36, 135, MaterialType.ALUMINUM_DUST)
                // Center tray: Silica Sand + Magnesium Grain
                fillRect(42, 136, 65, 147, MaterialType.SAND)
                fillRect(42, 128, 65, 135, MaterialType.MAGNESIUM_GRAIN)
                // Right tray: Sulfur + Charcoal + Blast Powder
                fillRect(71, 138, 93, 147, MaterialType.BLAST_POWDER)
                fillRect(71, 132, 81, 137, MaterialType.SULFUR_POWDER)
                fillRect(82, 132, 93, 137, MaterialType.CHARCOAL_DUST)
            }
        }
        engine.markAllRowsDirty()
        engine.renderPixels()
        return engine
    }

    fun exportFluds(page: SimulationPageEntity): String {
        val obj = org.json.JSONObject()
        obj.put("format", "fluds-v2")
        obj.put("name", page.name)
        obj.put("notes", page.notes)
        obj.put("ambientTempC", page.ambientTempC.toDouble())
        obj.put("gravityScale", page.gravityScale.toDouble())
        obj.put("gridWidth", page.gridWidth)
        obj.put("gridHeight", page.gridHeight)
        obj.put("particleCount", page.particleCount)
        obj.put("compressedGridBase64", page.compressedGridBase64)
        obj.put("customFuels", CustomFuelRegistry.serializeSpecsToJsonArray())
        obj.put("exportedAt", System.currentTimeMillis())
        return obj.toString(2)
    }

    fun importFluds(
        rawText: String,
        context: Context? = null,
        targetWidth: Int = BlockConfigRegistry.canvasWidth(),
        targetHeight: Int = BlockConfigRegistry.canvasHeight()
    ): SimulationPageEntity? {
        if (rawText.isBlank()) return null
        return try {
            val obj = org.json.JSONObject(rawText.trim())
            val format = obj.optString("format", "")
            if (!format.startsWith("fluds-")) return null
            val compressed = obj.optString("compressedGridBase64", "")
            val srcW = obj.optInt("gridWidth", 0)
            val srcH = obj.optInt("gridHeight", 0)
            val decoded = decode(
                base64 = compressed,
                expectedSize = targetWidth * targetHeight,
                srcWidth = srcW,
                srcHeight = srcH,
                dstWidth = targetWidth,
                dstHeight = targetHeight
            ) ?: return null

            val customArr = obj.optJSONArray("customFuels")
            if (customArr != null) {
                for (i in 0 until customArr.length()) {
                    val cObj = customArr.optJSONObject(i) ?: continue
                    val slotId = cObj.optInt("slotId", -1).toByte()
                    if (!CustomFuelRegistry.isCustomId(slotId)) continue
                    val isCustomized = cObj.optBoolean("isCustomized", false)
                    if (!isCustomized && slotId.toInt() in 43..46) continue
                    val fallback = CustomFuelRegistry.getSpec(slotId) ?: CustomFuelRegistry.getAllSpecs().first()
                    val burnRate = cObj.optDouble("burnRatePerTick", fallback.burnRatePerTick.toDouble()).toFloat()
                    val spec = CustomFuelSpec(
                        slotId = slotId,
                        name = cObj.optString("name", fallback.name),
                        formula = cObj.optString("formula", fallback.formula),
                        baseColor = cObj.optInt("baseColor", fallback.baseColor),
                        accentColor = cObj.optInt("accentColor", fallback.accentColor),
                        density = cObj.optDouble("density", fallback.density.toDouble()).toFloat(),
                        viscosity = cObj.optInt("viscosity", fallback.viscosity).coerceIn(1, 10),
                        flashPointC = cObj.optDouble("flashPointC", fallback.flashPointC.toDouble()).toFloat(),
                        autoIgnitionC = cObj.optDouble("autoIgnitionC", fallback.autoIgnitionC.toDouble()).toFloat(),
                        boilingPointC = cObj.optDouble("boilingPointC", fallback.boilingPointC.toDouble()).toFloat(),
                        combustionTempC = cObj.optDouble("combustionTempC", fallback.combustionTempC.toDouble()).toFloat(),
                        burnRatePerTick = burnRate,
                        flameColorStyle = cObj.optInt("flameColorStyle", fallback.flameColorStyle.toInt()).toByte(),
                        miscibility = runCatching {
                            MiscibilityGroup.valueOf(cObj.optString("miscibility", fallback.miscibility.name))
                        }.getOrDefault(fallback.miscibility),
                        producesSmoke = cObj.optBoolean("producesSmoke", fallback.producesSmoke),
                        isOxidizer = cObj.optBoolean("isOxidizer", fallback.isOxidizer),
                        isCustomized = true,
                        isFlammable = if (cObj.has("isFlammable")) cObj.optBoolean("isFlammable", true) else burnRate > 0f,
                        defaultTempC = cObj.optDouble("defaultTempC", fallback.defaultTempC.toDouble()).toFloat(),
                        specificHeat = cObj.optDouble("specificHeat", fallback.specificHeat.toDouble()).toFloat(),
                        thermalConductivity = cObj.optDouble("thermalConductivity", fallback.thermalConductivity.toDouble()).toFloat(),
                        freezingPointC = if (cObj.has("freezingPointC") && !cObj.isNull("freezingPointC")) cObj.optDouble("freezingPointC", -40.0).toFloat() else fallback.freezingPointC,
                        isRocketPropellant = cObj.optBoolean("isRocketPropellant", fallback.isRocketPropellant),
                        baseMaterialName = if (cObj.has("baseMaterialName") && !cObj.isNull("baseMaterialName")) cObj.optString("baseMaterialName") else fallback.baseMaterialName
                    )
                    CustomFuelRegistry.updateSpec(context, spec)
                }
            }

            val occupied = decoded.types.count { it.toInt() != 0 }
            val now = System.currentTimeMillis()
            val normalizedBase64 = if (srcW == targetWidth && srcH == targetHeight) {
                compressed
            } else {
                val eng = FluidEngine(width = targetWidth, height = targetHeight)
                eng.loadSnapshot(decoded.types, decoded.temps, decoded.life)
                encode(eng)
            }
            SimulationPageEntity(
                name = obj.optString("name", "Imported Project").trim().ifBlank { "Imported Project" },
                notes = obj.optString("notes", "").trim(),
                ambientTempC = obj.optDouble("ambientTempC", 22.0).toFloat().coerceIn(-200f, 300f),
                gravityScale = obj.optDouble("gravityScale", 1.0).toFloat().coerceIn(-2.0f, 2.0f),
                gridWidth = targetWidth,
                gridHeight = targetHeight,
                compressedGridBase64 = normalizedBase64,
                particleCount = occupied,
                createdAt = now,
                updatedAt = now
            )
        } catch (_: Exception) {
            null
        }
    }

    fun renderThumbnailPixels(
        compressedBase64: String,
        thumbWidth: Int = 54,
        thumbHeight: Int = 88,
        gridWidth: Int = 0,
        gridHeight: Int = 0
    ): IntArray? {
        val (decodedTypes, dims) = decodeTypesRaw(compressedBase64, gridWidth, gridHeight) ?: return null
        val (gridW, gridH) = dims
        val out = IntArray(thumbWidth * thumbHeight)
        val bgArgb = 0xFF06080D.toInt()
        for (ty in 0 until thumbHeight) {
            val sy0 = (ty * gridH) / thumbHeight
            val sy1 = (((ty + 1) * gridH) / thumbHeight).coerceAtLeast(sy0 + 1).coerceAtMost(gridH)
            for (tx in 0 until thumbWidth) {
                val sx0 = (tx * gridW) / thumbWidth
                val sx1 = (((tx + 1) * gridW) / thumbWidth).coerceAtLeast(sx0 + 1).coerceAtMost(gridW)
                var chosenId: Byte = 0
                for (sy in sy0 until sy1) {
                    val row = sy * gridW
                    for (sx in sx0 until sx1) {
                        val id = decodedTypes[row + sx]
                        if (id.toInt() != 0) {
                            chosenId = id
                            if (id != MaterialType.BASALT.id && id != MaterialType.STEEL.id && id != MaterialType.GLASS.id) {
                                break
                            }
                        }
                    }
                    if (chosenId.toInt() != 0 && chosenId != MaterialType.BASALT.id) break
                }
                out[ty * thumbWidth + tx] = if (chosenId.toInt() == 0) {
                    bgArgb
                } else {
                    if (((tx + ty) and 1) == 0) MaterialCatalog.baseColor(chosenId) else MaterialCatalog.accentColor(chosenId)
                }
            }
        }
        return out
    }
}

