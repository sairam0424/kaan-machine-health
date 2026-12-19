package app.kaan.capture

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread

/** Raw accelerometer samples. Timestamps are SensorEvent.timestamp in nanoseconds; gravity is included. */
class ImuCapture(
    val tNs: LongArray,
    val x: FloatArray,
    val y: FloatArray,
    val z: FloatArray,
    val sensorName: String,
    val sensorMinDelayUs: Int,
    val requestedPeriodUs: Int,
) {
    val size: Int get() = tNs.size
}

/**
 * Records the accelerometer on its own handler thread. Android 12+ caps the rate at 200 Hz unless
 * the app holds HIGH_SAMPLING_RATE_SENSORS (declared in the manifest). The requested period is
 * only a request: the delivered rate is measured from the timestamps afterwards.
 */
class ImuRecorder(private val sensorManager: SensorManager) : SensorEventListener {
    private val sensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val lock = Any()
    private var thread: HandlerThread? = null
    private var tNs = LongArray(INITIAL_CAPACITY)
    private var xs = FloatArray(INITIAL_CAPACITY)
    private var ys = FloatArray(INITIAL_CAPACITY)
    private var zs = FloatArray(INITIAL_CAPACITY)
    private var count = 0
    private var requestedUs = 0

    val available: Boolean get() = sensor != null

    val sampleCount: Int get() = synchronized(lock) { count }

    /**
     * How much the phone is shaking right now, in m/s2 with gravity removed: the spread of the
     * latest [window] samples (about 0.2 s). Drives the live bar on the recording screen.
     */
    fun recentRms(window: Int = 80): Double = synchronized(lock) {
        val n = minOf(window, count)
        if (n < 8) return 0.0
        val from = count - n
        var sx = 0.0
        var sy = 0.0
        var sz = 0.0
        for (i in from until count) {
            sx += xs[i]
            sy += ys[i]
            sz += zs[i]
        }
        val mx = sx / n
        val my = sy / n
        val mz = sz / n
        var acc = 0.0
        for (i in from until count) {
            val dx = xs[i] - mx
            val dy = ys[i] - my
            val dz = zs[i] - mz
            acc += dx * dx + dy * dy + dz * dz
        }
        kotlin.math.sqrt(acc / n)
    }

    fun start(requestedPeriodUs: Int = 2000): Boolean {
        val s = sensor ?: return false
        synchronized(lock) { count = 0 }
        requestedUs = requestedPeriodUs
        val t = HandlerThread("kaan-imu").also { it.start() }
        val registered = sensorManager.registerListener(this, s, requestedPeriodUs, Handler(t.looper))
        // A failed registration must not leave a looper thread behind for every attempt.
        if (registered) thread = t else t.quitSafely()
        return registered
    }

    fun stop(): ImuCapture {
        sensorManager.unregisterListener(this)
        thread?.quitSafely()
        thread = null
        return synchronized(lock) {
            ImuCapture(
                tNs = tNs.copyOf(count),
                x = xs.copyOf(count),
                y = ys.copyOf(count),
                z = zs.copyOf(count),
                sensorName = sensor?.name ?: "none",
                sensorMinDelayUs = sensor?.minDelay ?: 0,
                requestedPeriodUs = requestedUs,
            )
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        synchronized(lock) {
            if (count == tNs.size) grow()
            tNs[count] = event.timestamp
            xs[count] = event.values[0]
            ys[count] = event.values[1]
            zs[count] = event.values[2]
            count++
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun grow() {
        val n = tNs.size * 2
        tNs = tNs.copyOf(n)
        xs = xs.copyOf(n)
        ys = ys.copyOf(n)
        zs = zs.copyOf(n)
    }

    private companion object {
        const val INITIAL_CAPACITY = 40_000
    }
}
