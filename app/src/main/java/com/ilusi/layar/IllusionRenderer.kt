package com.ilusi.layar

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Menggambar frame video hanya pada "titik" kecil di setiap sel grid.
 * Piksel sisanya (celah) diisi hitam semi-transparan sehingga aplikasi
 * di belakang overlay terlihat lebih redup tetapi tetap tembus pandang.
 */
class IllusionRenderer(
    private val onSurface: (Surface) -> Unit,
    private val requestRender: () -> Unit,
) : GLSurfaceView.Renderer {

    @Volatile var cell = 3f
    @Volatile var dot = 2f
    @Volatile var dim = 0.55f
    @Volatile var bright = 1.0f
    @Volatile var cover = true
    @Volatile var videoW = 0
    @Volatile var videoH = 0

    private var program = 0
    private var texId = 0
    private var surfaceTexture: SurfaceTexture? = null
    private var surface: Surface? = null
    private val frameReady = AtomicBoolean(false)
    private val st = FloatArray(16).also { android.opengl.Matrix.setIdentityM(it, 0) }
    private var w = 1
    private var h = 1

    private val quad: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)); position(0)
        }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glDisable(GLES20.GL_BLEND)
        program = buildProgram(VERTEX, FRAGMENT)

        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        texId = t[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        surface?.release()
        surfaceTexture?.release()
        val tex = SurfaceTexture(texId)
        tex.setOnFrameAvailableListener {
            frameReady.set(true)
            requestRender()
        }
        surfaceTexture = tex
        val s = Surface(tex)
        surface = s
        onSurface(s)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        w = width.coerceAtLeast(1)
        h = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, w, h)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (frameReady.getAndSet(false)) {
            try {
                surfaceTexture?.updateTexImage()
                surfaceTexture?.getTransformMatrix(st)
            } catch (_: Exception) {
            }
        }
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(program)

        var cx = 1f
        var cy = 1f
        if (cover && videoW > 0 && videoH > 0) {
            val sa = w.toFloat() / h
            val va = videoW.toFloat() / videoH
            if (va > sa) cx = sa / va else cy = va / sa
        }

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uTex"), 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uSt"), 1, false, st, 0)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(program, "uRes"), w.toFloat(), h.toFloat())
        GLES20.glUniform2f(GLES20.glGetUniformLocation(program, "uCrop"), cx, cy)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uCell"), cell)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uDot"), dot)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uDim"), dim)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uBright"), bright)

        val pos = GLES20.glGetAttribLocation(program, "aPos")
        GLES20.glEnableVertexAttribArray(pos)
        GLES20.glVertexAttribPointer(pos, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(pos)
    }

    fun release() {
        surface?.release()
        surfaceTexture?.release()
        surface = null
        surfaceTexture = null
    }

    private fun buildProgram(vs: String, fs: String): Int {
        val v = compile(GLES20.GL_VERTEX_SHADER, vs)
        val f = compile(GLES20.GL_FRAGMENT_SHADER, fs)
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, v)
        GLES20.glAttachShader(p, f)
        GLES20.glLinkProgram(p)
        return p
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        return s
    }

    companion object {
        private const val VERTEX = """
            attribute vec2 aPos;
            void main() { gl_Position = vec4(aPos, 0.0, 1.0); }
        """

        private const val FRAGMENT = """
            #extension GL_OES_EGL_image_external : require
            precision highp float;
            uniform samplerExternalOES uTex;
            uniform mat4 uSt;
            uniform vec2 uRes;
            uniform vec2 uCrop;
            uniform float uCell;
            uniform float uDot;
            uniform float uDim;
            uniform float uBright;
            void main() {
                vec2 f = floor(gl_FragCoord.xy);
                vec2 c = floor(f / uCell);
                vec2 l = f - c * uCell;
                if (l.x < uDot && l.y < uDot) {
                    vec2 uv = (c * uCell + uDot * 0.5) / uRes;
                    uv = (uv - 0.5) * uCrop + 0.5;
                    vec4 t = uSt * vec4(uv, 0.0, 1.0);
                    vec3 rgb = min(texture2D(uTex, t.xy).rgb * uBright, vec3(1.0));
                    gl_FragColor = vec4(rgb, 1.0);
                } else {
                    gl_FragColor = vec4(0.0, 0.0, 0.0, uDim);
                }
            }
        """
    }
}
