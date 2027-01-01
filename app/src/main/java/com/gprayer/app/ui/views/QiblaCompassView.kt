package com.gprayer.app.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.AttributeSet
import android.view.View
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * A compass whose needle points at the qibla. Uses the rotation vector sensor,
 * and falls back to accelerometer + magnetometer on older devices.
 */
class QiblaCompassView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), SensorEventListener {

    private val palette: Palette = Palette.of(context)
    private val regular: Typeface = Fonts.regular(context)
    private val bold: Typeface = Fonts.bold(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val needle = Path()

    private var sensorManager: SensorManager? = null
    private var rotationSensor: Sensor? = null
    private var accelerometer: Sensor? = null
    private var magnetometer: Sensor? = null

    private var azimuth = 0f
    private var hasReading = false
    /** الزاوية بعد التنعيم؛ NaN معناها «لسه مفيش قراءة»، وأول قراءة بتتاخد كما هي. */
    private var smoothed = Float.NaN

    private val gravity = FloatArray(3)
    private val geomagnetic = FloatArray(3)
    private val rotationMatrix = FloatArray(9)
    private val remappedMatrix = FloatArray(9)
    private val orientation = FloatArray(3)

    var qiblaBearing: Float = 136f

    /**
     * SPEC: the qibla bearing is measured from true north, but the rotation sensors report
     * magnetic north. Without this correction the needle is off by the local declination —
     * a few degrees in Egypt and up to 20° in other places.
     */
    var magneticDeclination: Float = 0f
        set(value) {
            field = value
            invalidate()
        }

    var onAligned: ((Boolean) -> Unit)? = null

    /** آخر حالة محاذاة اتقالت — بند ٢٤: ما نبلّغش إلا لما الحالة تتغيّر. */
    private var lastAligned: Boolean? = null

    /** Sensor accuracy: 3 high, 2 medium, 1 low, 0 unreliable, -1 unknown. */
    var accuracy: Int = -1

    var onAccuracy: ((Int) -> Unit)? = null

    /**
     * SPEC: a renderer has no sensors. This seam lets a test say "this device has a compass" so the
     * screen can be photographed as it looks on a phone that has one; nothing in the app sets it.
     */
    internal var assumeSensorForTest = false

    val sensorAvailable: Boolean
        get() = assumeSensorForTest || rotationSensor != null || (accelerometer != null && magnetometer != null)
    val aligned: Boolean get() = hasReading && abs(normalize(qiblaBearing - azimuth)) < 5f

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val manager = sensorManager ?: return
        rotationSensor = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        magnetometer = manager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        if (rotationSensor != null) {
            manager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        } else {
            accelerometer?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
            magnetometer?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        }
    }

    override fun onDetachedFromWindow() {
        sensorManager?.unregisterListener(this)
        super.onDetachedFromWindow()
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                // بلاغ محمد (٣١ ديسمبر): «البوصلة مش مظبوطة». السبب الكلاسيكي: الحساس بيحسب
                // الاتجاه على أساس إن التليفون **مفرود** على الأرض. المستخدم بيشيله في إيده
                // واقف (شبه رأسي)، فالمحور بيتقلب والقراءة تطلع غلط بعشرات الدرجات.
                // الحل: لو التليفون قريب من الرأسي، بنعيد تعيين المحاور (X و Z) قبل حساب الزاوية.
                remapIfUpright()
                SensorManager.getOrientation(rotationMatrix, orientation)
                updateAzimuth(Math.toDegrees(orientation[0].toDouble()).toFloat())
            }
            Sensor.TYPE_ACCELEROMETER -> {
                System.arraycopy(event.values, 0, gravity, 0, 3)
                computeFallback()
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                System.arraycopy(event.values, 0, geomagnetic, 0, 3)
                computeFallback()
            }
        }
    }

    private fun computeFallback() {
        if (SensorManager.getRotationMatrix(rotationMatrix, null, gravity, geomagnetic)) {
            remapIfUpright()
            SensorManager.getOrientation(rotationMatrix, orientation)
            updateAzimuth(Math.toDegrees(orientation[0].toDouble()).toFloat())
        }
    }

    /**
     * التليفون المرفوع في الإيد بيتعامل معاملة التليفون المفرود — والمحاور بتختلف. بنعيد
     * تعيين المحاور (X و Z) لما زاوية الميل تبقى عدّت ٤٥°، فنفس القراءة تتقاس على الوضع
     * اللي المستخدم ماسك بيه فعلًا.
     */
    private fun remapIfUpright() {
        try {
            val pitch = Math.toDegrees(
                Math.atan2(-rotationMatrix[6].toDouble(), Math.hypot(rotationMatrix[7].toDouble(), rotationMatrix[8].toDouble()))
            )
            if (Math.abs(pitch) > 45.0) {
                SensorManager.remapCoordinateSystem(
                    rotationMatrix, SensorManager.AXIS_X, SensorManager.AXIS_Z, remappedMatrix
                )
                System.arraycopy(remappedMatrix, 0, rotationMatrix, 0, remappedMatrix.size)
            }
        } catch (e: Exception) {
            // أي فشل في إعادة التعيين يرجّعنا للمسار القديم — مفيش قراءة تتوقف.
        }
    }

    /**
     * الإبرة مش بتاخد قراءة الحساس زي ما هي: كل قراءة بتزوّدها خطوة صغيرة ناحية الهدف
     * على **أقصر مسار**، فالقراءات اللي بتترعش بتتهدّى، والإبرة ما تلفّش لفة كاملة
     * لما تعدّي من ٣٥٩ لـ٠. ولما تكون قريبة (أقل من درجتين) بتثبت مكانها.
     */
    private fun updateAzimuth(value: Float) {
        val target = normalize(value + magneticDeclination)
        smoothed = if (smoothed.isNaN()) {
            target
        } else {
            val delta = shortestDelta(smoothed, target)
            if (abs(delta) < DEAD_ZONE) smoothed else normalize(smoothed + SMOOTHING * delta)
        }
        azimuth = smoothed
        hasReading = true
        // بند ٢٤ (مراجعة ١ يناير): النداء كان بيتنفّذ مع كل قراءة حساس (عشرات في الثانية)
        // حتى والحالة زي ما هي. بقى مرة واحدة عند التغيّر بس.
        if (lastAligned != aligned) {
            lastAligned = aligned
            onAligned?.invoke(aligned)
        }
        invalidate()
    }

    /** أقصر فرق بين زاويتين: ٣٥٩ ← ٠ فرقها درجة واحدة، مش ٣٥٩. */
    private fun shortestDelta(from: Float, to: Float): Float {
        var d = (to - from) % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return d
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        this.accuracy = accuracy
        onAccuracy?.invoke(accuracy)
        invalidate()
    }

    private fun normalize(degrees: Float): Float {
        var d = degrees % 360f
        if (d < 0) d += 360f
        return d
    }

    private companion object {
        /** معامل التنعيم: ٠٫١٥ = هدوء واضح من غير تأخير محسوس في اللف. */
        const val SMOOTHING = 0.15f
        /** منطقة ثبات: فرق أقل من درجتين ما يحرّكش الإبرة. */
        const val DEAD_ZONE = 2f
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
    private fun sp(value: Float): Float = value * resources.displayMetrics.scaledDensity

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val radius = min(w, h) / 2f - dp(16f)

        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1.5f)
        paint.color = withAlpha(palette.muted, 70)
        canvas.drawCircle(cx, cy, radius, paint)

        // القرص بيلف عكس اتجاه الجهاز: حرف الشمال يفضل فوق الشمال الحقيقي، مش فوق الشاشة.
        // قبل كده القرص كان ثابت والإبرة بس اللي بتلف، فاللي بيقرا يقارن الإبرة بحرف
        // «ش» واقف فوق على طول، فيطلع الاتجاه غلط وهو صح.
        canvas.save()
        canvas.rotate(-azimuth, cx, cy)

        paint.strokeWidth = dp(1f)
        for (i in 0 until 72) {
            val angle = Math.toRadians((i * 5 - 90).toDouble())
            val major = i % 9 == 0
            paint.color = if (major) withAlpha(palette.gold, 160) else withAlpha(palette.muted, 70)
            val inner = radius - dp(if (major) 12f else 6f)
            canvas.drawLine(
                cx + (cos(angle) * inner).toFloat(), cy + (sin(angle) * inner).toFloat(),
                cx + (cos(angle) * radius).toFloat(), cy + (sin(angle) * radius).toFloat(),
                paint
            )
        }

        // SPEC: the four directions are named in the app's own language — Arabic letters in an
        // Arabic interface, N/E/S/W in English.
        val english = java.util.Locale.getDefault().language == "en"
        val labels = if (english) {
            listOf("N" to 0f, "E" to 90f, "S" to 180f, "W" to 270f)
        } else {
            listOf(context.getString(com.gprayer.app.R.string.compass_north) to 0f, context.getString(com.gprayer.app.R.string.compass_east) to 90f, context.getString(com.gprayer.app.R.string.compass_south) to 180f, context.getString(com.gprayer.app.R.string.compass_west) to 270f)
        }
        paint.style = Paint.Style.FILL
        paint.typeface = bold
        paint.textSize = sp(14f)
        paint.textAlign = Paint.Align.CENTER
        for ((label, angleDeg) in labels) {
            val angle = Math.toRadians((angleDeg - 90).toDouble())
            val r = radius - dp(26f)
            paint.color = if (angleDeg == 0f) palette.gold else palette.muted
            canvas.drawText(
                label,
                cx + (cos(angle) * r).toFloat(),
                cy + (sin(angle) * r).toFloat() + sp(4.5f),
                paint
            )
        }

        canvas.restore()

        // Qibla needle: زاوية القبلة من الشمال الحقيقي، مطروح منها اتجاه الجهاز
        val rotation = qiblaBearing - azimuth
        canvas.save()
        canvas.rotate(rotation, cx, cy)

        needle.reset()
        val tipLength = radius - dp(40f)
        needle.moveTo(cx, cy - tipLength)
        needle.lineTo(cx - dp(11f), cy)
        needle.lineTo(cx, cy + dp(18f))
        needle.lineTo(cx + dp(11f), cy)
        needle.close()

        paint.style = Paint.Style.FILL
        paint.color = withAlpha(palette.gold, if (aligned) 240 else 200)
        canvas.drawPath(needle, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1.2f)
        paint.color = palette.stroke
        canvas.drawPath(needle, paint)

        // Kaaba marker at the tip
        paint.style = Paint.Style.FILL
        paint.color = palette.gold
        val box = RectF(cx - dp(9f), cy - tipLength - dp(16f), cx + dp(9f), cy - tipLength - dp(2f))
        canvas.drawRoundRect(box, dp(2f), dp(2f), paint)
        paint.color = palette.bgDeep
        canvas.drawRect(
            RectF(box.left + dp(3f), box.top + dp(3f), box.right - dp(3f), box.top + dp(6f)),
            paint
        )
        canvas.restore()

        // Accuracy ring around the hub: the honest signal about how much to trust the needle.
        val accuracyColor = when {
            accuracy >= 3 -> palette.accent
            accuracy == 2 -> palette.gold
            accuracy == 1 -> palette.muted
            else -> palette.muted
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2.5f)
        paint.color = withAlpha(accuracyColor, if (hasReading) 220 else 70)
        canvas.drawCircle(cx, cy, dp(13f), paint)

        // Hub
        paint.style = Paint.Style.FILL
        paint.color = palette.bgDeep
        canvas.drawCircle(cx, cy, dp(7f), paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1.2f)
        paint.color = palette.gold
        canvas.drawCircle(cx, cy, dp(7f), paint)
        paint.style = Paint.Style.FILL
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0, 255)) shl 24)
}
