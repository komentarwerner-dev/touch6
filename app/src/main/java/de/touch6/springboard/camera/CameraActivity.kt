package de.touch6.springboard.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class CameraActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(de.touch6.springboard.ui.barsToHide(window.context))
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent { de.touch6.springboard.ui.ClassicFrame(de.touch6.springboard.LauncherState.get(this)) { CameraApp() } }
    }
}

private enum class Flash(val label: String, val mode: Int) {
    AUTO("Auto", ImageCapture.FLASH_MODE_AUTO), ON("Ein", ImageCapture.FLASH_MODE_ON), OFF("Aus", ImageCapture.FLASH_MODE_OFF)
}

@SuppressLint("MissingPermission")
@Composable
private fun CameraApp() {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = it[Manifest.permission.CAMERA] == true
    }
    LaunchedEffect(Unit) { if (!granted) ask.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) }

    var front by remember { mutableStateOf(false) }
    var videoMode by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf(Flash.AUTO) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var lastThumb by remember { mutableStateOf<ImageBitmap?>(null) }
    var lastUri by remember { mutableStateOf<Uri?>(null) }
    var focus by remember { mutableStateOf<Offset?>(null) }
    var zoom by remember { mutableFloatStateOf(0f) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var recordStart by remember { mutableLongStateOf(0L) }
    val iris = remember { Animatable(0f) } // 0 = offen, 1 = geschlossen

    val previewView = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val imageCapture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }
    val videoCapture = remember {
        VideoCapture.withOutput(Recorder.Builder().setQualitySelector(QualitySelector.from(Quality.FHD)).build())
    }

    // Kamera binden
    DisposableEffect(granted, front, videoMode) {
        if (!granted) return@DisposableEffect onDispose { }
        val providerFuture = ProcessCameraProvider.getInstance(ctx)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            provider.unbindAll()
            camera = runCatching {
                if (videoMode) provider.bindToLifecycle(lifecycle, selector, preview, videoCapture)
                else provider.bindToLifecycle(lifecycle, selector, preview, imageCapture)
            }.getOrNull()
            zoom = 0f
        }, ContextCompat.getMainExecutor(ctx))
        onDispose { runCatching { providerFuture.get().unbindAll() } }
    }
    LaunchedEffect(flash) { imageCapture.flashMode = flash.mode }

    fun loadThumb(uri: Uri) {
        scope.launch {
            lastUri = uri
            lastThumb = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.loadThumbnail(uri, Size(200, 200), null).asImageBitmap() }.getOrNull()
            }
        }
    }

    fun takePhoto() {
        scope.launch { iris.animateTo(1f, tween(140)); iris.animateTo(0f, tween(220)) }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "IMG_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/Camera")
        }
        val output = ImageCapture.OutputFileOptions.Builder(ctx.contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values).build()
        imageCapture.takePicture(output, ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(r: ImageCapture.OutputFileResults) { r.savedUri?.let { loadThumb(it) } }
            override fun onError(e: ImageCaptureException) {}
        })
    }

    fun toggleRecording() {
        val active = recording
        if (active != null) { active.stop(); recording = null; return }
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "VID_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "DCIM/Camera")
        }
        val opts = MediaStoreOutputOptions.Builder(ctx.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values).build()
        val pending = videoCapture.output.prepareRecording(ctx, opts)
        val withAudio = if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            pending.withAudioEnabled() else pending
        recordStart = System.currentTimeMillis()
        recording = withAudio.start(ContextCompat.getMainExecutor(ctx)) { e ->
            if (e is VideoRecordEvent.Finalize && !e.hasError()) loadThumb(e.outputResults.outputUri)
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        // Obere Leiste: Blitz und Kamerawechsel
        Box(
            Modifier.fillMaxWidth().height(56.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFF2A2A2A), Color(0xFF0C0C0C))))
                .padding(horizontal = 12.dp)
        ) {
            if (!videoMode && !front) Pill("⚡ ${flash.label}", Modifier.align(Alignment.CenterStart)) {
                flash = Flash.entries[(flash.ordinal + 1) % Flash.entries.size]
            }
            if (recording != null) {
                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(Unit) { while (true) { delay(500); now = System.currentTimeMillis() } }
                val s = (now - recordStart) / 1000
                BasicText("● ${"%02d:%02d".format(s / 60, s % 60)}", Modifier.align(Alignment.Center),
                    style = TextStyle(Color(0xFFFF4A3A), 17.sp, FontWeight.Bold))
            }
            Pill("⟲ Kamera", Modifier.align(Alignment.CenterEnd)) { if (recording == null) front = !front }
        }

        // Sucher
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (granted) {
                AndroidView({ previewView }, Modifier.fillMaxSize()
                    .pointerInput(camera) {
                        detectTapGestures { p ->
                            focus = p
                            val point = previewView.meteringPointFactory.createPoint(p.x, p.y)
                            camera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
                        }
                    }
                    .pointerInput(camera) {
                        detectTransformGestures { _, _, z, _ ->
                            zoom = (zoom + (z - 1f) * 0.6f).coerceIn(0f, 1f)
                            camera?.cameraControl?.setLinearZoom(zoom)
                        }
                    })
            } else {
                BasicText("Die Kamera braucht deine Erlaubnis.", Modifier.align(Alignment.Center).clickable {
                    ask.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                }.padding(20.dp), style = TextStyle(Color.White, 16.sp))
            }
            // Fokus-Rechteck
            focus?.let { p ->
                LaunchedEffect(p) { delay(1200); focus = null }
                Canvas(Modifier.offset { IntOffset((p.x - 60).roundToInt(), (p.y - 60).roundToInt()) }.size(42.dp)) {
                    drawRect(Color(0xFF4FA3FF), style = Stroke(2.dp.toPx()))
                }
            }
            // Blende beim Auslösen
            if (iris.value > 0f) Canvas(Modifier.fillMaxSize()) { drawIris(iris.value) }
        }

        // Untere Leiste: Vorschau, Auslöser, Foto/Video
        Box(
            Modifier.fillMaxWidth().height(96.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFFB9BCC2), Color(0xFF8E9298), Color(0xFF6E7278))))
                .drawBehind { drawLine(Color.White.copy(0.6f), Offset(0f, 1f), Offset(size.width, 1f), 2f) }
                .padding(horizontal = 16.dp)
        ) {
            Box(
                Modifier.align(Alignment.CenterStart).size(52.dp).clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF333333)).border(2.dp, Color.White, RoundedCornerShape(4.dp))
                    .clickable {
                        lastUri?.let { uri ->
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                            }
                        }
                    }
            ) { lastThumb?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }

            Shutter(Modifier.align(Alignment.Center), videoMode, recording != null) {
                if (videoMode) toggleRecording() else takePhoto()
            }

            ModeSwitch(videoMode, Modifier.align(Alignment.CenterEnd)) { if (recording == null) videoMode = it }
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars).fillMaxWidth().background(Color(0xFF6E7278)))
    }
}

/** Blende mit sechs Lamellen, die sich zur Mitte schließen. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawIris(t: Float) {
    val r = size.maxDimension
    val hole = r * (1f - t)
    val c = center
    val p = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
        for (i in 0 until 6) {
            val a = Math.toRadians(i * 60.0 + t * 40)
            val x = c.x + hole * cos(a).toFloat(); val y = c.y + hole * sin(a).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    drawPath(p, Color(0xFF1A1A1A))
    for (i in 0 until 6) rotate(i * 60f + t * 40, c) {
        drawLine(Color(0xFF3A3A3A), Offset(c.x + hole, c.y), Offset(c.x + r, c.y - r * 0.3f), 3f)
    }
}

@Composable
private fun Pill(label: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier.height(32.dp).clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF5A5A5A), Color(0xFF2A2A2A))))
            .border(1.dp, Color(0xFF777777), shape)
            .clickable(onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { BasicText(label, style = TextStyle(Color.White, 14.sp, FontWeight.Bold)) }
}

/** Silberner Auslöser mit Kamera- bzw. Aufnahmesymbol. */
@Composable
private fun Shutter(modifier: Modifier, video: Boolean, recording: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(36.dp)
    Box(
        modifier.size(120.dp, 64.dp).clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFFF7F7F7), Color(0xFFC9CBCF), Color(0xFFA9ACB1))))
            .border(1.dp, Color(0xFF55585E), shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (video) {
            Box(
                Modifier.size(if (recording) 22.dp else 26.dp)
                    .clip(if (recording) RoundedCornerShape(4.dp) else CircleShape)
                    .background(Brush.verticalGradient(listOf(Color(0xFFFF6B5B), Color(0xFFC8180A))))
            )
        } else {
            Canvas(Modifier.size(40.dp, 30.dp)) {
                val w = size.width; val h = size.height
                val ink = Color(0xFF3C3F45)
                drawRoundRect(ink, Offset(0f, h * 0.2f), size.copy(height = h * 0.8f), androidx.compose.ui.geometry.CornerRadius(5f))
                drawRect(ink, Offset(w * 0.34f, 0f), size.copy(width = w * 0.32f, height = h * 0.3f))
                drawCircle(Color(0xFFDADCE0), h * 0.28f, Offset(w / 2, h * 0.6f))
                drawCircle(ink, h * 0.18f, Offset(w / 2, h * 0.6f))
            }
        }
    }
}

/** Kleiner Schiebeschalter Foto ⇄ Video. */
@Composable
private fun ModeSwitch(video: Boolean, modifier: Modifier, onChange: (Boolean) -> Unit) {
    Row(modifier.clickable { onChange(!video) }, verticalAlignment = Alignment.CenterVertically) {
        BasicText("◉", style = TextStyle(if (!video) Color(0xFF222222) else Color(0xFF666666), 16.sp))
        Spacer(Modifier.width(4.dp))
        Box(
            Modifier.size(44.dp, 22.dp).clip(RoundedCornerShape(50))
                .background(Brush.verticalGradient(listOf(Color(0xFF6E7076), Color(0xFF9A9DA3))))
                .border(1.dp, Color(0xFF4A4C51), RoundedCornerShape(50))
        ) {
            Box(
                Modifier.align(if (video) Alignment.CenterEnd else Alignment.CenterStart).padding(2.dp).size(18.dp)
                    .clip(CircleShape).background(Brush.verticalGradient(listOf(Color.White, Color(0xFFBDBDBD))))
            )
        }
        Spacer(Modifier.width(4.dp))
        BasicText("▶", style = TextStyle(if (video) Color(0xFF222222) else Color(0xFF666666), 14.sp))
    }
}
