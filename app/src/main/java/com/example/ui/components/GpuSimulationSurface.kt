package com.example.ui.components

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Lock-light double-buffered pixel bridge between FluidEngine (CPU worker thread)
 * and OpenGL ES 2.0 GLSurfaceView (dedicated GPU render thread).
 *
 * Eliminates Bitmap.setPixels(), Skia bitmap re-uploads, and Compose Canvas invalidations.
 */
class SimulationGlBridge {
    private val lock = Any()
    private var stagingBuffers = Array(2) { IntArray(0) }
    private var frontIdx = 0
    private var stagedWidth = 0
    private var stagedHeight = 0
    private var frameSeq = 0L

    @Volatile
    private var attachedView: GLSurfaceView? = null

    val isAttached: Boolean
        get() = attachedView != null

    fun attachView(view: GLSurfaceView) {
        attachedView = view
        view.requestRender()
    }

    fun detachView(view: GLSurfaceView) {
        if (attachedView === view) {
            attachedView = null
        }
    }

    fun publishPixels(pixels: IntArray, width: Int, height: Int) {
        val required = width * height
        if (required <= 0 || pixels.size < required) return
        synchronized(lock) {
            val backIdx = 1 - frontIdx
            if (stagingBuffers[backIdx].size != required) {
                stagingBuffers[backIdx] = IntArray(required)
            }
            System.arraycopy(pixels, 0, stagingBuffers[backIdx], 0, required)
            frontIdx = backIdx
            stagedWidth = width
            stagedHeight = height
            frameSeq++
        }
        attachedView?.requestRender()
    }

    internal fun consumeLatestFrame(
        lastUploadedSeq: Long,
        targetWidth: Int,
        targetHeight: Int,
        reuseIntBuffer: IntBuffer?,
        reuseByteBuffer: ByteBuffer?
    ): ConsumedGlFrame? {
        synchronized(lock) {
            if (stagedWidth <= 0 || stagedHeight <= 0) return null
            if (frameSeq == lastUploadedSeq && stagedWidth == targetWidth && stagedHeight == targetHeight) {
                return null
            }
            val len = stagedWidth * stagedHeight
            val src = stagingBuffers[frontIdx]
            if (src.size < len) return null
            val byteCapacity = len * 4
            val byteBuf = if (reuseByteBuffer != null && reuseByteBuffer.capacity() == byteCapacity) {
                reuseByteBuffer.clear()
                reuseByteBuffer
            } else {
                ByteBuffer.allocateDirect(byteCapacity).order(ByteOrder.nativeOrder())
            }
            val intBuf = if (reuseIntBuffer != null && byteBuf === reuseByteBuffer) {
                reuseIntBuffer.clear()
                reuseIntBuffer
            } else {
                byteBuf.asIntBuffer()
            }
            intBuf.put(src, 0, len)
            intBuf.rewind()
            byteBuf.rewind()
            return ConsumedGlFrame(
                seq = frameSeq,
                width = stagedWidth,
                height = stagedHeight,
                byteBuffer = byteBuf,
                intBuffer = intBuf
            )
        }
    }

    internal class ConsumedGlFrame(
        val seq: Long,
        val width: Int,
        val height: Int,
        val byteBuffer: ByteBuffer,
        val intBuffer: IntBuffer
    )
}

private class SimulationGlRenderer(
    private val bridge: SimulationGlBridge
) : GLSurfaceView.Renderer {

    private val vertexCoords = floatArrayOf(
        -1f, -1f, 0f, 1f,
         1f, -1f, 1f, 1f,
        -1f,  1f, 0f, 0f,
         1f,  1f, 1f, 0f
    )
    private val quadBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(vertexCoords.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(vertexCoords)
            position(0)
        }

    private var program = 0
    private var textureId = 0
    private var aPositionLoc = -1
    private var aTexCoordLoc = -1
    private var uTextureLoc = -1

    private var texWidth = 0
    private var texHeight = 0
    private var lastSeq = -1L
    private var nativeBytes: ByteBuffer? = null
    private var nativeInts: IntBuffer? = null

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_BLEND)

        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        // Little-endian ARGB int bytes in memory are [B, G, R, A], so sampling GL_RGBA
        // puts B->.r, G->.g, R->.b. Swizzling c.bgr restores exact RGB on GPU with zero CPU loop!
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        program = GLES20.glCreateProgram().also { prog ->
            GLES20.glAttachShader(prog, vShader)
            GLES20.glAttachShader(prog, fShader)
            GLES20.glLinkProgram(prog)
        }
        GLES20.glDeleteShader(vShader)
        GLES20.glDeleteShader(fShader)

        aPositionLoc = GLES20.glGetAttribLocation(program, "aPosition")
        aTexCoordLoc = GLES20.glGetAttribLocation(program, "aTexCoord")
        uTextureLoc = GLES20.glGetUniformLocation(program, "uTexture")

        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        textureId = textures[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 4)
        texWidth = 0
        texHeight = 0
        lastSeq = -1L
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        val frame = bridge.consumeLatestFrame(
            lastUploadedSeq = lastSeq,
            targetWidth = texWidth,
            targetHeight = texHeight,
            reuseIntBuffer = nativeInts,
            reuseByteBuffer = nativeBytes
        )
        if (frame != null) {
            nativeBytes = frame.byteBuffer
            nativeInts = frame.intBuffer
            lastSeq = frame.seq
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
            if (frame.width != texWidth || frame.height != texHeight) {
                texWidth = frame.width
                texHeight = frame.height
                GLES20.glTexImage2D(
                    GLES20.GL_TEXTURE_2D,
                    0,
                    GLES20.GL_RGBA,
                    texWidth,
                    texHeight,
                    0,
                    GLES20.GL_RGBA,
                    GLES20.GL_UNSIGNED_BYTE,
                    frame.byteBuffer
                )
            } else {
                GLES20.glTexSubImage2D(
                    GLES20.GL_TEXTURE_2D,
                    0,
                    0,
                    0,
                    texWidth,
                    texHeight,
                    GLES20.GL_RGBA,
                    GLES20.GL_UNSIGNED_BYTE,
                    frame.byteBuffer
                )
            }
        }

        if (texWidth <= 0 || texHeight <= 0) {
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            return
        }

        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId)
        GLES20.glUniform1i(uTextureLoc, 0)

        quadBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aPositionLoc)
        GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 16, quadBuffer)

        quadBuffer.position(2)
        GLES20.glEnableVertexAttribArray(aTexCoordLoc)
        GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, 16, quadBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(aPositionLoc)
        GLES20.glDisableVertexAttribArray(aTexCoordLoc)
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        return shader
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec2 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
                vTexCoord = aTexCoord;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vTexCoord;
            uniform sampler2D uTexture;
            void main() {
                vec4 c = texture2D(uTexture, vTexCoord);
                gl_FragColor = vec4(c.b, c.g, c.r, 1.0);
            }
        """
    }
}

private class SimulationGLSurfaceView(
    context: Context,
    bridge: SimulationGlBridge
) : GLSurfaceView(context) {
    init {
        setEGLContextClientVersion(2)
        preserveEGLContextOnPause = true
        setRenderer(SimulationGlRenderer(bridge))
        renderMode = RENDERMODE_WHEN_DIRTY
    }
}

@Composable
fun GpuSimulationSurface(
    bridge: SimulationGlBridge,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val glViewHolder = remember { arrayOfNulls<GLSurfaceView>(1) }

    DisposableEffect(lifecycleOwner, bridge) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glViewHolder[0]?.onResume()
                Lifecycle.Event.ON_PAUSE -> glViewHolder[0]?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glViewHolder[0]?.let { view ->
                bridge.detachView(view)
                view.onPause()
            }
            glViewHolder[0] = null
        }
    }

    AndroidView(
        factory = { ctx ->
            SimulationGLSurfaceView(ctx, bridge).also { view ->
                glViewHolder[0] = view
                bridge.attachView(view)
            }
        },
        update = { view ->
            glViewHolder[0] = view
            bridge.attachView(view)
        },
        modifier = modifier
    )
}
