package com.xnotes.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.xnotes.R
import com.xnotes.core.model.ImageItem
import com.xnotes.core.model.Model3D
import com.xnotes.core.model.Model3DException
import com.xnotes.core.model.ModelCamera
import com.xnotes.core.model.Model3DParser
import com.xnotes.core.model.ModelMesh
import com.xnotes.ui.icons.XnotesIcons
import com.xnotes.ui.theme.LocalPalette
import com.xnotes.ui.theme.toComposeColor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot

private sealed class ModelLoad {
    object Loading : ModelLoad()
    class Ready(val mesh: ModelMesh) : ModelLoad()
    class Failed(val reason: String) : ModelLoad()
}

/**
 * Floating lightbox for an interactive 3D frame. The static preview stays on the page; this
 * window loads the raw model only while open, renders it in a native GLES 2.0 surface (no WebView
 * or JS bridge, fully offline), and destroys the GL context when the dialog leaves composition.
 */
@Composable
internal fun Model3DViewerDialog(editor: Editor) {
    val item = editor.modelViewerTarget ?: return
    val model = item.model ?: return
    // Reading contentVersion ensures closing/switching the note clears a stale target.
    editor.contentVersion
    val alive = editor.state.document.pages.any { p -> p.items.any { it === item } }
    if (!alive) {
        LaunchedEffect(item) { editor.closeModelViewer() }
        return
    }
    val palette = LocalPalette.current
    val context = LocalContext.current
    DisposableEffect(Unit) { onDispose { editor.closeModelViewer() } }
    var load by remember(item, model) { mutableStateOf<ModelLoad>(ModelLoad.Loading) }
    LaunchedEffect(item, model, model.file?.absolutePath) {
        load = ModelLoad.Loading
        val file = model.file
        if (file == null || !file.isFile) {
            load = ModelLoad.Failed(context.getString(R.string.model_viewer_missing))
            return@LaunchedEffect
        }
        val result = withContext(Dispatchers.Default) {
            try {
                ModelLoad.Ready(Model3DParser.parse(file, model.format))
            } catch (e: Model3DException) {
                ModelLoad.Failed(e.message ?: context.getString(R.string.model_viewer_failed))
            } catch (_: OutOfMemoryError) {
                ModelLoad.Failed(context.getString(R.string.model_import_too_large))
            } catch (_: Throwable) {
                ModelLoad.Failed(context.getString(R.string.model_viewer_failed))
            }
        }
        load = result
    }
    val shape = MaterialTheme.shapes.large
    Dialog(
        onDismissRequest = { editor.closeModelViewer() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .widthIn(max = 900.dp)
                .fillMaxHeight(0.92f)
                .clip(shape)
                .background(palette.menuBg.toComposeColor())
                .border(1.dp, palette.border.toComposeColor(), shape)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(XnotesIcons.cube, null, tint = palette.accent.toComposeColor(), modifier = Modifier.size(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        model.title.ifBlank { stringResource(R.string.model_viewer_title) },
                        color = palette.text.toComposeColor(),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        model.extension.uppercase(),
                        color = palette.textDim.toComposeColor(),
                        fontSize = 11.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.surface.toComposeColor())
                        .clickable { editor.closeModelViewer() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(XnotesIcons.close, stringResource(R.string.close), tint = palette.text.toComposeColor(), modifier = Modifier.size(18.dp))
                }
            }
            when (val state = load) {
                is ModelLoad.Loading -> Box(
                    Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(12.dp)).background(palette.surface.toComposeColor()),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = palette.accent.toComposeColor(), modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                        Text(stringResource(R.string.model_viewer_loading), color = palette.textDim.toComposeColor(), fontSize = 13.sp)
                    }
                }
                is ModelLoad.Failed -> Box(
                    Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(12.dp)).background(palette.surface.toComposeColor()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(state.reason, color = palette.textDim.toComposeColor(), fontSize = 13.sp, modifier = Modifier.padding(20.dp))
                }
                is ModelLoad.Ready -> ModelGlPanel(editor, item, model, state.mesh, palette, Modifier.fillMaxWidth().weight(1f))
            }
            Text(
                stringResource(R.string.model_viewer_hint),
                color = palette.textDim.toComposeColor(),
                fontSize = 11.5.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun ModelGlPanel(
    editor: Editor,
    item: ImageItem,
    model: Model3D,
    mesh: ModelMesh,
    palette: com.xnotes.ui.theme.Palette,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    var viewer by remember(mesh) { mutableStateOf<ModelGlView?>(null) }
    var ready by remember(mesh) { mutableStateOf(false) }
    var updating by remember(mesh) { mutableStateOf(false) }
    val bgArgb = palette.surface.toArgb()
    Column(modifier) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surface.toComposeColor()),
            contentAlignment = Alignment.Center,
        ) {
            // Square viewport so the GL capture (1:1 FBO) reproduces exactly the angle and framing
            // the user sees when "Update preview" is pressed.
            val side = minOf(maxWidth, maxHeight)
            AndroidView(
                modifier = Modifier.size(side),
                factory = { ctx ->
                    ModelGlView(ctx, mesh, bgArgb) { ready = true }.also { viewer = it }
                },
                update = { it.setBackgroundArgb(bgArgb) },
                onRelease = { gl ->
                    if (viewer === gl) viewer = null
                    ready = false
                    gl.release()
                },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Spacer(Modifier.weight(1f))
            com.xnotes.ui.SheetButton(
                stringResource(R.string.model_viewer_reset),
                kind = com.xnotes.ui.ButtonKind.PLAIN,
                icon = XnotesIcons.restore,
                enabled = ready,
            ) { viewer?.resetCamera() }
            com.xnotes.ui.SheetButton(
                if (updating) stringResource(R.string.model_viewer_update_preview) + "…" else stringResource(R.string.model_viewer_update_preview),
                kind = com.xnotes.ui.ButtonKind.CONFIRM,
                icon = XnotesIcons.check,
                enabled = ready && !updating,
            ) {
                val gl = viewer ?: return@SheetButton
                updating = true
                gl.requestPreviewCapture { bmp ->
                    if (bmp == null) {
                        updating = false
                        editor.message = context.getString(R.string.model_preview_failed)
                    } else {
                        editor.updateModelPreview(item, bmp)
                        updating = false
                    }
                }
            }
        }
    }
    DisposableEffect(lifecycle, viewer) {
        val gl = viewer
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> gl?.onPause()
                Lifecycle.Event.ON_RESUME -> gl?.onResume()
                else -> Unit
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
}

/**
 * Hardware-accelerated GLES 2.0 model view. The mesh is uploaded once per surface; touch input
 * orbits with one finger, zooms with a pinch and pans with two fingers. A square FBO capture
 * produces the updated canvas preview without depending on the dialog's aspect ratio.
 */
@SuppressLint("ViewConstructor")
private class ModelGlView(
    context: Context,
    private val mesh: ModelMesh,
    backgroundArgb: Int,
    private val onSurfaceReady: () -> Unit,
) : GLSurfaceView(context), GLSurfaceView.Renderer {
    private val camera = ModelCamera()
    @Volatile private var bgColor = backgroundArgb
    private var program = 0
    private var uView = 0
    private var uProj = 0
    private var uNormal = 0
    private var uLight = 0
    private var uColor = 0
    private var aPos = 0
    private var aNormal = 0
    private var posId = 0
    private var normId = 0
    private var surfaceW = 1
    private var surfaceH = 1
    private var released = false

    private var lastX = 0f
    private var lastY = 0f
    private var lastDist = 0f
    private var lastCx = 0f
    private var lastCy = 0f

    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val normalMatrix = FloatArray(9)

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        preserveEGLContextOnPause = false
        setRenderer(this)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun setBackgroundArgb(argb: Int) {
        if (bgColor == argb) return
        bgColor = argb
        requestRender()
    }

    fun resetCamera() {
        camera.reset()
        requestRender()
    }

    fun release() {
        if (released) return
        released = true
        runCatching { onPause() }
    }

    override fun onSurfaceCreated(gl: javax.microedition.khronos.opengles.GL10?, config: javax.microedition.khronos.egl.EGLConfig?) {
        GLES20.glClearColor(red(bgColor), green(bgColor), blue(bgColor), 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        program = buildProgram()
        if (program == 0) return
        uView = GLES20.glGetUniformLocation(program, "uView")
        uProj = GLES20.glGetUniformLocation(program, "uProj")
        uNormal = GLES20.glGetUniformLocation(program, "uNormal")
        uLight = GLES20.glGetUniformLocation(program, "uLight")
        uColor = GLES20.glGetUniformLocation(program, "uColor")
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aNormal = GLES20.glGetAttribLocation(program, "aNormal")
        val ids = IntArray(2)
        GLES20.glGenBuffers(2, ids, 0)
        posId = ids[0]; normId = ids[1]
        upload(posId, mesh.positions)
        upload(normId, mesh.normals)
        post { if (!released) onSurfaceReady() }
    }

    override fun onSurfaceChanged(gl: javax.microedition.khronos.opengles.GL10?, width: Int, height: Int) {
        surfaceW = width.coerceAtLeast(1)
        surfaceH = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, surfaceW, surfaceH)
    }

    override fun onDrawFrame(gl: javax.microedition.khronos.opengles.GL10?) {
        if (released || program == 0) return
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, surfaceW, surfaceH)
        GLES20.glClearColor(red(bgColor), green(bgColor), blue(bgColor), 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val snap = camera.snapshot()
        System.arraycopy(ModelCamera.viewMatrix(snap), 0, viewMatrix, 0, 16)
        System.arraycopy(ModelCamera.projectionMatrix(surfaceW.toFloat() / surfaceH.toFloat()), 0, projMatrix, 0, 16)
        fillNormalMatrix(snap)
        drawMesh()
    }

    fun requestPreviewCapture(onResult: (Bitmap?) -> Unit) {
        if (released) { onResult(null); return }
        queueEvent {
            val bmp = if (released) null else runCatching { captureLocked(1024) }.getOrNull()
            post { if (released) bmp?.recycle() else onResult(bmp) }
        }
    }

    private fun captureLocked(size: Int): Bitmap? {
        if (program == 0) return null
        val fbo = IntArray(1); val color = IntArray(1); val depth = IntArray(1)
        GLES20.glGenFramebuffers(1, fbo, 0)
        GLES20.glGenTextures(1, color, 0)
        GLES20.glGenRenderbuffers(1, depth, 0)
        try {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo[0])
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, color[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, size, size, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, color[0], 0)
            GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, depth[0])
            GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, size, size)
            GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, depth[0])
            if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) return null
            GLES20.glViewport(0, 0, size, size)
            GLES20.glClearColor(0f, 0f, 0f, 0f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
            val snap = camera.snapshot()
            System.arraycopy(ModelCamera.viewMatrix(snap), 0, viewMatrix, 0, 16)
            System.arraycopy(ModelCamera.projectionMatrix(1f), 0, projMatrix, 0, 16)
            fillNormalMatrix(snap)
            drawMesh()
            val buf = ByteBuffer.allocateDirect(size * size * 4).order(ByteOrder.nativeOrder())
            GLES20.glPixelStorei(GLES20.GL_PACK_ALIGNMENT, 1)
            GLES20.glReadPixels(0, 0, size, size, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
            val pixels = IntArray(size * size)
            buf.position(0)
            var i = 0
            while (i < pixels.size) {
                val r = buf.get().toInt() and 0xFF
                val g = buf.get().toInt() and 0xFF
                val b = buf.get().toInt() and 0xFF
                val a = buf.get().toInt() and 0xFF
                pixels[i++] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            // GL rows are bottom-up; flip into top-down bitmap order.
            var top = 0; var bottom = size - 1
            while (top < bottom) {
                val ro = top * size; val bo = bottom * size
                for (x in 0 until size) {
                    val t = pixels[ro + x]; pixels[ro + x] = pixels[bo + x]; pixels[bo + x] = t
                }
                top++; bottom--
            }
            return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
            GLES20.glDeleteRenderbuffers(1, depth, 0)
            GLES20.glDeleteTextures(1, color, 0)
            GLES20.glDeleteFramebuffers(1, fbo, 0)
            GLES20.glViewport(0, 0, surfaceW, surfaceH)
            GLES20.glClearColor(red(bgColor), green(bgColor), blue(bgColor), 1f)
            requestRender()
        }
    }

    private fun fillNormalMatrix(snap: ModelCamera.Snapshot) {
        val r = snap.rotation()
        // Column-major mat3 matching the view rotation used by the vertex shader.
        normalMatrix[0] = r[0].toFloat(); normalMatrix[1] = r[3].toFloat(); normalMatrix[2] = r[6].toFloat()
        normalMatrix[3] = r[1].toFloat(); normalMatrix[4] = r[4].toFloat(); normalMatrix[5] = r[7].toFloat()
        normalMatrix[6] = r[2].toFloat(); normalMatrix[7] = r[5].toFloat(); normalMatrix[8] = r[8].toFloat()
    }

    private fun drawMesh() {
        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(uView, 1, false, viewMatrix, 0)
        GLES20.glUniformMatrix4fv(uProj, 1, false, projMatrix, 0)
        GLES20.glUniformMatrix3fv(uNormal, 1, false, normalMatrix, 0)
        GLES20.glUniform3f(uLight, 0.36f / 0.997f, 0.55f / 0.997f, 0.75f / 0.997f)
        GLES20.glUniform3f(uColor, 0.54f, 0.72f, 0.94f)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, posId)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 0, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, normId)
        GLES20.glEnableVertexAttribArray(aNormal)
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 0, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, mesh.faceCount * 3)
        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aNormal)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glUseProgram(0)
    }

    private fun upload(id: Int, data: FloatArray) {
        val buf = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(data).position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, id)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, data.size * 4, buf, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun buildProgram(): Int {
        val vs = compile(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fs = compile(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        if (vs == 0 || fs == 0) { if (vs != 0) GLES20.glDeleteShader(vs); if (fs != 0) GLES20.glDeleteShader(fs); return 0 }
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vs); GLES20.glAttachShader(p, fs)
        GLES20.glLinkProgram(p)
        val linked = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, linked, 0)
        GLES20.glDeleteShader(vs); GLES20.glDeleteShader(fs)
        if (linked[0] == 0) { GLES20.glDeleteProgram(p); return 0 }
        return p
    }

    private fun compile(type: Int, source: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, source)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) { GLES20.glDeleteShader(s); return 0 }
        return s
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (released) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lastX = event.x; lastY = event.y
                lastDist = 0f
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount >= 2) initTwoFinger(event)
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2) {
                    val p0 = event.getX(0); val q0 = event.getY(0)
                    val p1 = event.getX(1); val q1 = event.getY(1)
                    val dist = hypot(p1 - p0, q1 - q0)
                    val cx = (p0 + p1) * 0.5f; val cy = (q0 + q1) * 0.5f
                    if (lastDist > 0.001f && dist > 0.001f) {
                        camera.zoomBy(dist / lastDist)
                        camera.panBy(cx - lastCx, cy - lastCy, height.coerceAtLeast(1))
                    }
                    lastDist = dist; lastCx = cx; lastCy = cy
                    requestRender()
                } else {
                    val dx = event.x - lastX; val dy = event.y - lastY
                    lastX = event.x; lastY = event.y
                    camera.drag(dx, dy, resources.displayMetrics.density)
                    requestRender()
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val upIdx = event.actionIndex
                val remain = if (upIdx == 0) 1 else 0
                if (remain < event.pointerCount) {
                    lastX = event.getX(remain); lastY = event.getY(remain)
                }
                lastDist = 0f
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                lastDist = 0f
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }

    private fun initTwoFinger(event: MotionEvent) {
        if (event.pointerCount < 2) return
        val p0 = event.getX(0); val q0 = event.getY(0)
        val p1 = event.getX(1); val q1 = event.getY(1)
        lastDist = hypot(p1 - p0, q1 - q0)
        lastCx = (p0 + p1) * 0.5f; lastCy = (q0 + q1) * 0.5f
    }

    private fun red(argb: Int): Float = ((argb ushr 16) and 0xFF) / 255f
    private fun green(argb: Int): Float = ((argb ushr 8) and 0xFF) / 255f
    private fun blue(argb: Int): Float = (argb and 0xFF) / 255f

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec3 aPos;
            attribute vec3 aNormal;
            uniform mat4 uView;
            uniform mat4 uProj;
            uniform mat3 uNormal;
            varying vec3 vN;
            void main() {
                gl_Position = uProj * uView * vec4(aPos, 1.0);
                vN = uNormal * aNormal;
            }
        """
        private const val FRAGMENT_SHADER = """
            precision mediump float;
            varying vec3 vN;
            uniform vec3 uLight;
            uniform vec3 uColor;
            void main() {
                vec3 n = normalize(vN);
                float diff = abs(dot(n, uLight));
                vec3 h = normalize(uLight + vec3(0.0, 0.0, 1.0));
                float spec = pow(abs(dot(n, h)), 22.0) * 0.32;
                float shade = clamp(0.34 + 0.72 * diff + spec, 0.25, 1.35);
                gl_FragColor = vec4(clamp(uColor * shade, 0.0, 1.0), 1.0);
            }
        """
    }
}

