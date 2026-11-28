package com.example.spectrumanalyzer

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class SpectrumUiState(
    val isAnalyzing: Boolean = false,
    val peakFrequencyHz: Float = 0f,
    val peakDb: Float = -80f,
    val magnitudesDb: FloatArray = FloatArray(0)
)

class SpectrumAnalyzerController(
    private val sampleRate: Int = 44100,
    private val fftSize: Int = 512
) {
    private val fft = Radix2Fft(fftSize)
    private var audioRecord: AudioRecord? = null
    private var analysisJob: Job? = null

    private val _uiState = MutableStateFlow(SpectrumUiState())
    val uiState: StateFlow<SpectrumUiState> = _uiState.asStateFlow()

    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope) {
        if (_uiState.value.isAnalyzing) return

        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = maxOf(minBuf, fftSize * 2)

        val recorder = AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.MIC)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferSize)
            .build()

        audioRecord = recorder
        recorder.startRecording()
        _uiState.value = _uiState.value.copy(isAnalyzing = true)

        analysisJob = scope.launch(Dispatchers.Default) {
            val ringBuffer = ShortArray(fftSize)
            val readChunk = ShortArray(minOf(1024, fftSize))

            while (isActive && recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                val readCount = recorder.read(readChunk, 0, readChunk.size)
                if (readCount > 0) {
                    // 古いサンプルをシフトして最新サンプルを末尾へ追加
                    val shift = minOf(readCount, fftSize)
                    if (shift < fftSize) {
                        System.arraycopy(ringBuffer, shift, ringBuffer, 0, fftSize - shift)
                    }
                    System.arraycopy(readChunk, 0, ringBuffer, fftSize - shift, shift)

                    val mags = fft.computeMagnitude(ringBuffer)
                    val dbs = FloatArray(mags.size)
                    var maxDb = -80f
                    var maxBin = 0

                    for (k in 1 until mags.size) {
                        val db = fft.toDb(mags[k])
                        dbs[k] = db
                        if (db > maxDb) {
                            maxDb = db
                            maxBin = k
                        }
                    }

                    val peakHz = maxBin.toFloat() * sampleRate / fftSize
                    _uiState.value = SpectrumUiState(
                        isAnalyzing = true,
                        peakFrequencyHz = peakHz,
                        peakDb = maxDb,
                        magnitudesDb = dbs
                    )
                }
            }
        }
    }

    fun stop() {
        analysisJob?.cancel()
        analysisJob = null

        audioRecord?.let { recorder ->
            try {
                if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    recorder.stop()
                }
            } finally {
                recorder.release()
            }
        }
        audioRecord = null
        _uiState.value = _uiState.value.copy(isAnalyzing = false)
    }
}