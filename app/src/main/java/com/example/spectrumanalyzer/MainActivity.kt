package com.example.spectrumanalyzer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.example.spectrumanalyzer.ui.theme.SpectrumAnalyzerTheme
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.util.Locale
import androidx.compose.ui.geometry.Size

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SpectrumAnalyzerTheme {
                SpectrumScreen()
                // Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                //     Greeting(
                //         name = "Android",
                //         modifier = Modifier.padding(innerPadding)
                //     )
                // }
            }
        }
    }
}

@Composable
fun Greeting(name: String, modifier: Modifier = Modifier) {
    Text(
        text = "Hello $name!",
        modifier = modifier
    )
}

@Preview(showBackground = true)
@Composable
fun GreetingPreview() {
    SpectrumAnalyzerTheme {
        Greeting("Android")
    }
}

@Composable
fun SpectrumScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember { SpectrumAnalyzerController(sampleRate = 44100, fftSize = 512) }
    val state by controller.uiState.collectAsState()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            controller.start(scope)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            controller.stop()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Button(
            onClick = {
                if (state.isAnalyzing) {
                    controller.stop()
                } else {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        controller.start(scope)
                    } else {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (state.isAnalyzing) "Stop" else "Start")
        }

        Text(
            text = String.format(
                Locale.US,
                "Peak: %.1f Hz (%.1f dB)",
                state.peakFrequencyHz,
                state.peakDb
            ),
            style = MaterialTheme.typography.titleMedium
        )

        Spacer(modifier = Modifier.height(4.dp))

        // 0〜22000 Hz の範囲を棒グラフで描画
        SpectrumBarCanvas(
            magnitudesDb = state.magnitudesDb,
            sampleRate = 44100,
            fftSize = 512,
            maxDisplayHz = 22000f,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}

@Composable
private fun SpectrumLineCanvas(
    magnitudesDb: FloatArray,
    sampleRate: Int,
    fftSize: Int,
    maxDisplayHz: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (magnitudesDb.isEmpty() || size.width <= 0f || size.height <= 0f) return@Canvas

        val hzPerBin = sampleRate.toFloat() / fftSize
        val maxBin = ((maxDisplayHz / hzPerBin).toInt())
            .coerceIn(2, magnitudesDb.size - 1)

        val minDb = -80f
        val maxDb = 0f
        val path = Path()

        for (bin in 1..maxBin) {
            val xRatio = (bin - 1).toFloat() / (maxBin - 1).coerceAtLeast(1)
            val x = xRatio * size.width

            val clampedDb = magnitudesDb[bin].coerceIn(minDb, maxDb)
            val yRatio = (clampedDb - minDb) / (maxDb - minDb)
            val y = size.height * (1f - yRatio)

            if (bin == 1) {
                path.moveTo(x, y)
            } else {
                path.lineTo(x, y)
            }
        }

        // 基準グリッド線
        drawLine(
            color = Color.LightGray,
            start = Offset(0f, size.height * 0.5f),
            end = Offset(size.width, size.height * 0.5f),
            strokeWidth = 1f
        )

        drawPath(
            path = path,
            color = Color(0xFF1565C0),
            style = Stroke(width = 3f)
        )
    }
}

@Composable
private fun SpectrumBarCanvas(
    magnitudesDb: FloatArray,
    sampleRate: Int,
    fftSize: Int,
    maxDisplayHz: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (magnitudesDb.isEmpty() || size.width <= 0f || size.height <= 0f) return@Canvas

        val hzPerBin = sampleRate.toFloat() / fftSize
        val maxBin = ((maxDisplayHz / hzPerBin).toInt())
            .coerceIn(2, magnitudesDb.size - 1)

        val minDb = -80f
        val maxDb = 0f

        // 基準グリッド線（-40dBライン）
        drawLine(
            color = Color.LightGray,
            start = Offset(0f, size.height * 0.5f),
            end = Offset(size.width, size.height * 0.5f),
            strokeWidth = 1f
        )

        val barCount = maxBin // bin = 1 .. maxBin の本数
        val slotWidth = size.width / barCount
        val gap = (slotWidth * 0.2f).coerceIn(1f, 4f)
        val barWidth = (slotWidth - gap).coerceAtLeast(1f)

        for (bin in 1..maxBin) {
            val index = bin - 1
            val left = index * slotWidth + gap * 0.5f

            val clampedDb = magnitudesDb[bin].coerceIn(minDb, maxDb)
            val yRatio = (clampedDb - minDb) / (maxDb - minDb)
            val barHeight = size.height * yRatio
            val top = size.height - barHeight

            drawRect(
                color = Color(0xFF1565C0),
                topLeft = Offset(left, top),
                size = Size(width = barWidth, height = barHeight)
            )
        }
    }
}