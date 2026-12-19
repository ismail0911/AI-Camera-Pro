package com.aicamerapro

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

class MainActivity : AppCompatActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private lateinit var captureButton: Button
    private lateinit var videoButton: Button
    private lateinit var zoomBar: SeekBar
    private lateinit var cameraExecutor: ExecutorService
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var camera: Camera? = null
    private var enhanceNextPhoto = true
    private var videoMode = false

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (hasPermissions()) startCamera() else {
                toast("Нужны разрешения камеры и микрофона")
                finish()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraExecutor = Executors.newSingleThreadExecutor()
        buildInterface()
        if (hasPermissions()) startCamera()
        else permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
    }

    private fun hasPermissions() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        root.addView(previewView, LinearLayout.LayoutParams(-1, 0, 1f))

        status = TextView(this).apply {
            text = "AI CAMERA PRO  •  PHOTO PRO"
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(8, 10, 8, 4)
        }
        root.addView(status)

        val zoomLabel = TextView(this).apply {
            text = "ZOOM"
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        root.addView(zoomLabel)
        zoomBar = SeekBar(this).apply {
            max = 300
            progress = 0
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val minZoom = camera?.cameraInfo?.zoomState?.value?.minZoomRatio ?: 1f
                    val maxZoom = camera?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 1f
                    val ratio = minZoom + (maxZoom - minZoom) * (progress / 300f)
                    camera?.cameraControl?.setZoomRatio(ratio)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        root.addView(zoomBar)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(8, 8, 8, 18)
        }
        val modeButton = Button(this).apply {
            text = "PHOTO / VIDEO"
            setOnClickListener {
                videoMode = !videoMode
                captureButton.visibility = if (videoMode) View.GONE else View.VISIBLE
                videoButton.visibility = if (videoMode) View.VISIBLE else View.GONE
                status.text = if (videoMode) "AI CAMERA PRO  •  VIDEO PRO" else "AI CAMERA PRO  •  PHOTO PRO"
            }
        }
        captureButton = Button(this).apply {
            text = "● PHOTO"
            setOnClickListener { takePhoto() }
        }
        videoButton = Button(this).apply {
            text = "● REC"
            visibility = View.GONE
            setOnClickListener { toggleVideo() }
        }
        val enhanceButton = Button(this).apply {
            text = "AI ENHANCE: ON"
            setOnClickListener {
                enhanceNextPhoto = !enhanceNextPhoto
                text = if (enhanceNextPhoto) "AI ENHANCE: ON" else "AI ENHANCE: OFF"
            }
        }
        controls.addView(modeButton, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(captureButton, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(videoButton, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(enhanceButton, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(controls)
        setContentView(root)
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .build()
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(
                        Quality.FHD,
                        androidx.camera.video.FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                    )).build()
                videoCapture = VideoCapture.withOutput(recorder)

                provider.unbindAll()
                camera = provider.bindToLifecycle(
                    this, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture, videoCapture
                )
                status.text = "AI CAMERA PRO  •  PHOTO PRO"
                zoomBar.progress = 0
            } catch (e: Exception) {
                toast("Не удалось запустить камеру: ${e.localizedMessage}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhoto() {
        val capture = imageCapture ?: return
        val name = "AICamera_${timestamp()}.jpg"
        val file = File(cacheDir, name)
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        capture.takePicture(options, cameraExecutor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                try {
                    if (enhanceNextPhoto) {
                        val bitmap = BitmapFactory.decodeFile(file.absolutePath)
                        if (bitmap != null) {
                            val enhanced = enhance(bitmap)
                            saveBitmap(enhanced, "AICamera_AI_${timestamp()}.jpg")
                            enhanced.recycle()
                            bitmap.recycle()
                        } else saveFile(file, name)
                    } else saveFile(file, name)
                    file.delete()
                    runOnUiThread { toast(if (enhanceNextPhoto) "Фото сохранено с улучшением" else "Фото сохранено") }
                } catch (e: Exception) {
                    runOnUiThread { toast("Ошибка обработки фото: ${e.localizedMessage}") }
                }
            }
            override fun onError(exception: ImageCaptureException) {
                runOnUiThread { toast("Ошибка фото: ${exception.localizedMessage}") }
            }
        })
    }

    // Lightweight classic enhancement: contrast, mild saturation and sharpening.
    // This is image processing, not a trained generative AI model.
    private fun enhance(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val input = IntArray(w * h)
        src.getPixels(input, 0, w, 0, 0, w, h)
        val output = input.copyOf()
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val c = input[i]
                val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
                val avg = (r + g + b) / 3f
                val nr = ((r - 128) * 1.08f + 128).toInt()
                val ng = ((g - 128) * 1.08f + 128).toInt()
                val nb = ((b - 128) * 1.08f + 128).toInt()
                val neighbors = (Color.red(input[i-1]) + Color.red(input[i+1]) +
                    Color.red(input[i-w]) + Color.red(input[i+w])) / 4f
                val sharpen = (r + (r - neighbors) * 0.22f).toInt()
                output[i] = Color.rgb(
                    min(255, max(0, (nr * 0.9f + sharpen * 0.1f).toInt())),
                    min(255, max(0, ng)),
                    min(255, max(0, nb))
                )
            }
        }
        return Bitmap.createBitmap(output, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun saveBitmap(bitmap: Bitmap, name: String) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/AI Camera Pro")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
        contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
    }

    private fun saveFile(file: File, name: String) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/AI Camera Pro")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
        contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
    }

    private fun toggleVideo() {
        val capture = videoCapture ?: return
        val active = recording
        if (active != null) {
            active.stop()
            recording = null
            videoButton.text = "● REC"
            return
        }
        val file = File(cacheDir, "AICamera_${timestamp()}.mp4")
        val output = FileOutputOptions.Builder(file).build()
        var pending = capture.output.prepareRecording(this, output)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            pending = pending.withAudioEnabled()
        }
        recording = pending.start(ContextCompat.getMainExecutor(this)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> runOnUiThread { videoButton.text = "■ STOP" }
                is VideoRecordEvent.Finalize -> {
                    recording = null
                    if (!event.hasError()) {
                        saveVideo(file)
                        runOnUiThread {
                            videoButton.text = "● REC"
                            toast("Видео сохранено")
                        }
                    } else {
                        file.delete()
                        runOnUiThread { toast("Ошибка видео: ${event.error}") }
                    }
                }
            }
        }
    }

    private fun saveVideo(file: File) {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/AI Camera Pro")
        }
        val uri: Uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return
        contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
        file.delete()
    }

    private fun timestamp() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        super.onDestroy()
        recording?.stop()
        cameraExecutor.shutdown()
    }
}
