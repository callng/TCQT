package com.owo233.tcqt.features.appearance.liquidglass

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * 设备倾斜角度追踪器（1:1 对齐 miuix `DeviceTilt.android.kt` 与 KernelSU `rememberQuantizedGravityAngle`）。
 *
 * 仅在底栏可见且附着窗口时注册旋转矢量传感器，按 3° 步进量化重力矢量投影角度，
 * 在角度实际变化时通知玻璃高光刷新，静置不产生多余重绘。
 */
internal class GravityTiltTracker(
    context: Context,
    private val onAngleChanged: (Float) -> Unit,
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    private val rotationMatrix = FloatArray(9)
    private var smoothGravityX = 0f
    private var smoothGravityY = 0f
    private var initialized = false
    private var registered = false

    var currentAngle: Float = DEFAULT_ANGLE
        private set

    fun start() {
        if (registered || sensorManager == null || sensor == null) return
        registered = sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        if (!registered || sensorManager == null) return
        sensorManager.unregisterListener(this)
        registered = false
        initialized = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        val gravityX = -rotationMatrix[6]
        val gravityY = -rotationMatrix[7]
        if (!initialized) {
            smoothGravityX = gravityX
            smoothGravityY = gravityY
            initialized = true
        } else {
            smoothGravityX += (gravityX - smoothGravityX) * SMOOTHING
            smoothGravityY += (gravityY - smoothGravityY) * SMOOTHING
        }
        val magSq = smoothGravityX * smoothGravityX + smoothGravityY * smoothGravityY
        val quantized = if (magSq > GRAVITY_DIR_THRESHOLD_SQ) {
            (atan2(smoothGravityY, smoothGravityX) / GRAVITY_ANGLE_STEP_RAD).roundToInt() *
                GRAVITY_ANGLE_STEP_RAD
        } else {
            DEFAULT_ANGLE
        }
        if (abs(quantized - currentAngle) > ANGLE_EPSILON) {
            currentAngle = quantized
            onAngleChanged(quantized)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        const val DEFAULT_ANGLE: Float = (-PI / 2).toFloat()
        private const val SMOOTHING = 0.15f
        private const val GRAVITY_DIR_THRESHOLD_SQ = 0.01f
        private const val GRAVITY_ANGLE_STEP_RAD = (3.0 * PI / 180.0).toFloat()
        private const val ANGLE_EPSILON = 1e-4f
    }
}
