package com.example.spectrumanalyzer

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.sin

class Radix2Fft(private val n: Int) {
    init {
        require(n > 0 && (n and (n - 1)) == 0) { "FFT size must be a power of 2" }
    }

    private val hannWindow = DoubleArray(n) { i ->
        0.5 * (1.0 - cos(2.0 * PI * i / (n - 1)))
    }

    // pcmShorts: AudioRecordから読み取ったShortArray（長さn）
    // 戻り値: ナイキスト周波数(N/2)までのマグニチュード配列
    fun computeMagnitude(pcmShorts: ShortArray): DoubleArray {
        val real = DoubleArray(n)
        val imag = DoubleArray(n)

        for (i in 0 until n) {
            val sample = if (i < pcmShorts.size) pcmShorts[i] / 32768.0 else 0.0
            real[i] = sample * hannWindow[i]
        }

        // ビット反転置換
        var j = 0
        for (i in 0 until n) {
            if (i < j) {
                val tmpR = real[i]; real[i] = real[j]; real[j] = tmpR
                val tmpI = imag[i]; imag[j] = imag[j]; imag[j] = tmpI
            }
            var m = n shr 1
            while (m >= 1 && j >= m) {
                j -= m
                m = m shr 1
            }
            j += m
        }

        // バタフライ演算
        var size = 2
        while (size <= n) {
            val half = size shr 1
            val angleStep = -2.0 * PI / size
            for (start in 0 until n step size) {
                for (k in 0 until half) {
                    val angle = angleStep * k
                    val wCos = cos(angle)
                    val wSin = sin(angle)
                    val idxEven = start + k
                    val idxOdd = idxEven + half

                    val tReal = wCos * real[idxOdd] - wSin * imag[idxOdd]
                    val tImag = wSin * real[idxOdd] + wCos * imag[idxOdd]

                    real[idxOdd] = real[idxEven] - tReal
                    imag[idxOdd] = imag[idxEven] - tImag
                    real[idxEven] += tReal
                    imag[idxEven] += tImag
                }
            }
            size = size shl 1
        }

        val halfN = n / 2
        return DoubleArray(halfN) { k ->
            hypot(real[k], imag[k]) / halfN
        }
    }

    fun toDb(magnitude: Double, floorDb: Float = -80f): Float {
        val db = (20.0 * log10(magnitude.coerceAtLeast(1e-7))).toFloat()
        return db.coerceAtLeast(floorDb)
    }
}