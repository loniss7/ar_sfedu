package ru.lab.geoar.ar

import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLES30.*
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

internal class CameraBackground {
    private val positions = floats(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
    private val uv = floats(*FloatArray(8))
    private val vertices = buffer(positions, GL_STATIC_DRAW)
    private val coordinates = buffer(uv, GL_DYNAMIC_DRAW)
    private val program = program(
        """
        attribute vec2 aPosition;
        attribute vec2 aUv;
        varying vec2 vUv;
        void main() {
            gl_Position = vec4(aPosition, 0.0, 1.0);
            vUv = aUv;
        }
        """.trimIndent(),
        """
        #extension GL_OES_EGL_image_external : require
        precision mediump float;
        varying vec2 vUv;
        uniform samplerExternalOES uCamera;
        void main() {
            gl_FragColor = texture2D(uCamera, vUv);
        }
        """.trimIndent(),
    )
    private val position = glGetAttribLocation(program, "aPosition")
    private val uvAttribute = glGetAttribLocation(program, "aUv")
    private val sampler = glGetUniformLocation(program, "uCamera")
    private var hasCoordinates = false

    val texture: Int = IntArray(1).also { glGenTextures(1, it, 0) }.single().also {
        glBindTexture(GL_TEXTURE_EXTERNAL_OES, it)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
    }

    fun draw(frame: Frame) {
        if (frame.timestamp == 0L) return
        if (!hasCoordinates || frame.hasDisplayGeometryChanged()) {
            positions.rewind()
            uv.rewind()
            frame.transformCoordinates2d(
                Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, positions,
                Coordinates2d.TEXTURE_NORMALIZED, uv,
            )
            uv.rewind()
            glBindBuffer(GL_ARRAY_BUFFER, coordinates)
            glBufferSubData(GL_ARRAY_BUFFER, 0, uv.capacity() * Float.SIZE_BYTES, uv)
            hasCoordinates = true
        }

        glDisable(GL_DEPTH_TEST)
        glDepthMask(false)
        glUseProgram(program)
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_EXTERNAL_OES, texture)
        glUniform1i(sampler, 0)
        attribute(vertices, position, 2)
        attribute(coordinates, uvAttribute, 2)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        glDisableVertexAttribArray(position)
        glDisableVertexAttribArray(uvAttribute)
        glDepthMask(true)
    }
}

internal class CubeMesh {
    companion object {
        const val HALF_EDGE = 0.09f
    }

    private val program = program(
        """
        uniform mat4 uMvp;
        attribute vec3 aPosition;
        attribute vec3 aColor;
        varying vec3 vColor;
        void main() {
            gl_Position = uMvp * vec4(aPosition, 1.0);
            vColor = aColor;
        }
        """.trimIndent(),
        """
        precision mediump float;
        varying vec3 vColor;
        void main() {
            gl_FragColor = vec4(vColor, 1.0);
        }
        """.trimIndent(),
    )
    private val position = glGetAttribLocation(program, "aPosition")
    private val color = glGetAttribLocation(program, "aColor")
    private val transform = glGetUniformLocation(program, "uMvp")
    private val geometry = cubeVertices()
    private val vertices = buffer(geometry, GL_STATIC_DRAW)

    fun draw(mvp: FloatArray) {
        glEnable(GL_DEPTH_TEST)
        glUseProgram(program)
        glUniformMatrix4fv(transform, 1, false, mvp, 0)
        val stride = 6 * Float.SIZE_BYTES
        attribute(vertices, position, 3, stride)
        attribute(vertices, color, 3, stride, 3 * Float.SIZE_BYTES)
        glDrawArrays(GL_TRIANGLES, 0, geometry.capacity() / 6)
        glDisableVertexAttribArray(position)
        glDisableVertexAttribArray(color)
    }

    private fun cubeVertices(): FloatBuffer {
        val half = HALF_EDGE
        val top = 2 * half
        val corners = arrayOf(
            floatArrayOf(-half, 0f, -half), floatArrayOf(half, 0f, -half),
            floatArrayOf(half, top, -half), floatArrayOf(-half, top, -half),
            floatArrayOf(-half, 0f, half), floatArrayOf(half, 0f, half),
            floatArrayOf(half, top, half), floatArrayOf(-half, top, half),
        )
        val faces = arrayOf(
            intArrayOf(0, 1, 2, 3), intArrayOf(4, 5, 6, 7),
            intArrayOf(0, 4, 7, 3), intArrayOf(1, 5, 6, 2),
            intArrayOf(0, 1, 5, 4), intArrayOf(3, 2, 6, 7),
        )
        val brightness = floatArrayOf(0.65f, 0.9f, 0.75f, 0.82f, 0.55f, 1f)
        val triangles = intArrayOf(0, 1, 2, 0, 2, 3)
        val data = floats(*FloatArray(faces.size * triangles.size * 6))
        for ((face, cornersOnFace) in faces.withIndex()) {
            val light = brightness[face]
            for (index in triangles) {
                data.put(corners[cornersOnFace[index]])
                data.put(0.15f * light).put(0.85f * light).put(light)
            }
        }
        data.rewind()
        return data
    }
}

private fun floats(vararg data: Float): FloatBuffer =
    ByteBuffer.allocateDirect(data.size * Float.SIZE_BYTES)
        .order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(data); rewind() }

private fun buffer(data: FloatBuffer, usage: Int): Int {
    val name = IntArray(1)
    glGenBuffers(1, name, 0)
    glBindBuffer(GL_ARRAY_BUFFER, name[0])
    glBufferData(GL_ARRAY_BUFFER, data.capacity() * Float.SIZE_BYTES, data, usage)
    return name[0]
}

private fun attribute(buffer: Int, location: Int, size: Int, stride: Int = 0, offset: Int = 0) {
    glBindBuffer(GL_ARRAY_BUFFER, buffer)
    glEnableVertexAttribArray(location)
    glVertexAttribPointer(location, size, GL_FLOAT, false, stride, offset)
}

private fun program(vertex: String, fragment: String): Int {
    val vertexShader = shader(GL_VERTEX_SHADER, vertex)
    val fragmentShader = shader(GL_FRAGMENT_SHADER, fragment)
    val program = glCreateProgram()
    glAttachShader(program, vertexShader)
    glAttachShader(program, fragmentShader)
    glLinkProgram(program)
    glDeleteShader(vertexShader)
    glDeleteShader(fragmentShader)
    val status = IntArray(1)
    glGetProgramiv(program, GL_LINK_STATUS, status, 0)
    check(status[0] == GL_TRUE) { glGetProgramInfoLog(program) }
    return program
}

private fun shader(kind: Int, source: String): Int {
    val shader = glCreateShader(kind)
    glShaderSource(shader, source)
    glCompileShader(shader)
    val status = IntArray(1)
    glGetShaderiv(shader, GL_COMPILE_STATUS, status, 0)
    check(status[0] == GL_TRUE) { glGetShaderInfoLog(shader) }
    return shader
}
