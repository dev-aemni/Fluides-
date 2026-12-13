package com.example.data

import com.example.simulation.FullEngineState
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

class LiveSessionSnapshot(
    val activePageId: Long,
    val showHomeMenu: Boolean,
    val selectedMaterialId: Byte,
    val lastDispensableMaterialId: Byte,
    val toolModeName: String,
    val brushLevel: Int,
    val isRunning: Boolean,
    val speedMultiplier: Float,
    val thermalVision: Boolean,
    val tiltGravityEnabled: Boolean,
    val hasUnsavedChanges: Boolean,
    val probeGridX: Int,
    val probeGridY: Int,
    val engineState: FullEngineState
)

object LiveSessionStore {

    private const val MAGIC = 0x464C5331 // "FLS1"
    private const val VERSION = 1
    const val FILE_NAME = "live_session_v1.bin"

    fun sessionFile(filesDir: File): File = File(filesDir, FILE_NAME)

    fun saveToFile(file: File, snapshot: LiveSessionSnapshot): Boolean {
        val parent = file.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmpFile = File(file.parentFile, "${file.name}.tmp")
        return try {
            val es = snapshot.engineState
            val size = es.width * es.height
            FileOutputStream(tmpFile).use { fos ->
                BufferedOutputStream(fos, 16 * 1024).use { bos ->
                    val headerOut = DataOutputStream(bos)
                    headerOut.writeInt(MAGIC)
                    headerOut.writeInt(VERSION)
                    headerOut.flush()

                    val deflater = Deflater(Deflater.BEST_SPEED)
                    DeflaterOutputStream(bos, deflater, 16 * 1024).use { defOut ->
                        val dos = DataOutputStream(defOut)
                        dos.writeLong(snapshot.activePageId)
                        dos.writeBoolean(snapshot.showHomeMenu)
                        dos.writeByte(snapshot.selectedMaterialId.toInt())
                        dos.writeByte(snapshot.lastDispensableMaterialId.toInt())
                        dos.writeUTF(snapshot.toolModeName)
                        dos.writeInt(snapshot.brushLevel)
                        dos.writeBoolean(snapshot.isRunning)
                        dos.writeFloat(snapshot.speedMultiplier)
                        dos.writeBoolean(snapshot.thermalVision)
                        dos.writeBoolean(snapshot.tiltGravityEnabled)
                        dos.writeBoolean(snapshot.hasUnsavedChanges)
                        dos.writeInt(snapshot.probeGridX)
                        dos.writeInt(snapshot.probeGridY)

                        dos.writeInt(es.width)
                        dos.writeInt(es.height)
                        dos.writeFloat(es.ambientTempC)
                        dos.writeFloat(es.gravityScale)
                        dos.writeFloat(es.gravityX)
                        dos.writeFloat(es.gravityY)
                        dos.writeBoolean(es.thermalVision)
                        dos.writeBoolean(es.autoCraftEnabled)
                        dos.writeInt(es.tickCounter)

                        dos.write(es.types, 0, size)
                        dos.write(es.life, 0, size)
                        dos.write(es.flameStyle, 0, size)

                        val flags = ByteArray(size)
                        for (i in 0 until size) {
                            var f = 0
                            if (es.burning[i]) f = f or 1
                            if (es.noCraftMask[i]) f = f or 2
                            flags[i] = f.toByte()
                        }
                        dos.write(flags, 0, size)

                        val floatScratch = ByteArray(size * 4)
                        val floatBuf = ByteBuffer.wrap(floatScratch).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                        writeFloatArray(dos, floatScratch, floatBuf, es.temps, size)
                        writeFloatArray(dos, floatScratch, floatBuf, es.fuelRemainder, size)
                        writeFloatArray(dos, floatScratch, floatBuf, es.vx, size)
                        writeFloatArray(dos, floatScratch, floatBuf, es.vy, size)
                        writeFloatArray(dos, floatScratch, floatBuf, es.fracX, size)
                        writeFloatArray(dos, floatScratch, floatBuf, es.fracY, size)

                        dos.flush()
                    }
                    deflater.end()
                }
            }
            if (file.exists() && !tmpFile.renameTo(file)) {
                file.delete()
                tmpFile.renameTo(file)
            } else if (!file.exists()) {
                tmpFile.renameTo(file)
            } else {
                true
            }
        } catch (_: Exception) {
            runCatching { tmpFile.delete() }
            false
        }
    }

    fun loadFromFile(file: File): LiveSessionSnapshot? {
        if (!file.exists() || file.length() <= 8L) return null
        return try {
            FileInputStream(file).use { fis ->
                BufferedInputStream(fis, 16 * 1024).use { bis ->
                    val headerIn = DataInputStream(bis)
                    val magic = headerIn.readInt()
                    val version = headerIn.readInt()
                    if (magic != MAGIC || version != VERSION) return null

                    InflaterInputStream(bis).use { infIn ->
                        val dis = DataInputStream(infIn)
                        val activePageId = dis.readLong()
                        val showHomeMenu = dis.readBoolean()
                        val selectedMaterialId = dis.readByte()
                        val lastDispensableMaterialId = dis.readByte()
                        val toolModeName = dis.readUTF()
                        val brushLevel = dis.readInt()
                        val isRunning = dis.readBoolean()
                        val speedMultiplier = dis.readFloat()
                        val thermalVision = dis.readBoolean()
                        val tiltGravityEnabled = dis.readBoolean()
                        val hasUnsavedChanges = dis.readBoolean()
                        val probeGridX = dis.readInt()
                        val probeGridY = dis.readInt()

                        val width = dis.readInt()
                        val height = dis.readInt()
                        if (width <= 0 || height <= 0 || width.toLong() * height.toLong() > 200_000L) {
                            return null
                        }
                        val size = width * height
                        val ambientTempC = dis.readFloat()
                        val gravityScale = dis.readFloat()
                        val gravityX = dis.readFloat()
                        val gravityY = dis.readFloat()
                        val engineThermalVision = dis.readBoolean()
                        val autoCraftEnabled = dis.readBoolean()
                        val tickCounter = dis.readInt()

                        val types = ByteArray(size)
                        val life = ByteArray(size)
                        val flameStyle = ByteArray(size)
                        val flags = ByteArray(size)
                        dis.readFully(types)
                        dis.readFully(life)
                        dis.readFully(flameStyle)
                        dis.readFully(flags)

                        val burning = BooleanArray(size)
                        val noCraftMask = BooleanArray(size)
                        for (i in 0 until size) {
                            val f = flags[i].toInt() and 0xFF
                            burning[i] = (f and 1) != 0
                            noCraftMask[i] = (f and 2) != 0
                        }

                        val floatScratch = ByteArray(size * 4)
                        val floatBuf = ByteBuffer.wrap(floatScratch).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                        val temps = readFloatArray(dis, floatScratch, floatBuf, size)
                        val fuelRemainder = readFloatArray(dis, floatScratch, floatBuf, size)
                        val vx = readFloatArray(dis, floatScratch, floatBuf, size)
                        val vy = readFloatArray(dis, floatScratch, floatBuf, size)
                        val fracX = readFloatArray(dis, floatScratch, floatBuf, size)
                        val fracY = readFloatArray(dis, floatScratch, floatBuf, size)

                        LiveSessionSnapshot(
                            activePageId = activePageId,
                            showHomeMenu = showHomeMenu,
                            selectedMaterialId = selectedMaterialId,
                            lastDispensableMaterialId = lastDispensableMaterialId,
                            toolModeName = toolModeName,
                            brushLevel = brushLevel,
                            isRunning = isRunning,
                            speedMultiplier = speedMultiplier,
                            thermalVision = thermalVision,
                            tiltGravityEnabled = tiltGravityEnabled,
                            hasUnsavedChanges = hasUnsavedChanges,
                            probeGridX = probeGridX,
                            probeGridY = probeGridY,
                            engineState = FullEngineState(
                                width = width,
                                height = height,
                                ambientTempC = ambientTempC,
                                gravityScale = gravityScale,
                                gravityX = gravityX,
                                gravityY = gravityY,
                                thermalVision = engineThermalVision,
                                autoCraftEnabled = autoCraftEnabled,
                                tickCounter = tickCounter,
                                types = types,
                                temps = temps,
                                life = life,
                                vx = vx,
                                vy = vy,
                                fracX = fracX,
                                fracY = fracY,
                                burning = burning,
                                flameStyle = flameStyle,
                                fuelRemainder = fuelRemainder,
                                noCraftMask = noCraftMask
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeFloatArray(
        dos: DataOutputStream,
        scratch: ByteArray,
        floatBuf: java.nio.FloatBuffer,
        src: FloatArray,
        size: Int
    ) {
        floatBuf.clear()
        floatBuf.put(src, 0, size)
        dos.write(scratch, 0, size * 4)
    }

    private fun readFloatArray(
        dis: DataInputStream,
        scratch: ByteArray,
        floatBuf: java.nio.FloatBuffer,
        size: Int
    ): FloatArray {
        dis.readFully(scratch, 0, size * 4)
        val out = FloatArray(size)
        floatBuf.clear()
        floatBuf.get(out, 0, size)
        return out
    }
}
