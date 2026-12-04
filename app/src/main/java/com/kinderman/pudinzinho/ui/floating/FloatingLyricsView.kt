package com.kinderman.pudinzinho.ui.floating

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Spannable
import android.text.Spanned
import android.text.SpannableString
import android.text.method.LinkMovementMethod
import android.text.style.URLSpan
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.toColorInt
import androidx.core.view.doOnLayout
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.LyricsCredit
import com.kinderman.pudinzinho.data.preferences.PreferencesStore
import kotlin.math.abs

/** Presentation and gestures only; the service owns window geometry and playback. */
internal class FloatingLyricsView(
    context: Context,
    private val onMove: (Int, Int) -> Unit,
    private val onResize: (Int, Int, Int) -> Unit,
    private val onScale: (Float) -> Unit,
    private val onGestureEnd: () -> Unit,
    private val onMinimize: () -> Unit,
    private val onExpand: () -> Unit,
    private val onMode: () -> Unit,
    private val onClose: () -> Unit,
) : FrameLayout(context) {
    constructor(context: Context) : this(
        context = context,
        onMove = { _, _ -> },
        onResize = { _, _, _ -> },
        onScale = {},
        onGestureEnd = {},
        onMinimize = {},
        onExpand = {},
        onMode = {},
        onClose = {},
    )

    private val dark = PreferencesStore(context).darkMode
    private var primary = (if (dark) "#F2ADC6" else "#A43D63").toColorInt()
    private var ink = (if (dark) "#F7E7ED" else "#34242C").toColorInt()
    private var muted = (if (dark) "#D8BEC9" else "#78616B").toColorInt()
    private var surface = (if (dark) "#21191F" else "#FFF8F6").toColorInt()
    private var variant = (if (dark) "#3C2C35" else "#F3E5E8").toColorInt()
    private val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val heading = label(15f, primary).apply {
        typeface = resources.getFont(R.font.pixelify_regular)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    private val detail = label(11f, muted).apply {
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    private val verse = label(24f, ink).apply {
        setLineSpacing(dp(6).toFloat(), 1.12f)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(10), dp(12), dp(10), dp(18))
    }
    private val scroll = ScrollView(context).apply {
        isFillViewport = true
        addView(verse, LayoutParams(-1, -2))
    }
    private val credits = label(10f, muted).apply {
        tag = "lyrics-credit"
        movementMethod = LinkMovementMethod.getInstance()
        setLinkTextColor(primary)
        visibility = GONE
    }
    private val mode = control("♪", R.string.floating_full, onMode)
    private val expand = control("⤢", R.string.floating_expand, onExpand)
    private val bubble = ImageView(context).apply {
        setImageResource(R.drawable.floating_pudding)
        setPadding(dp(10), dp(10), dp(10), dp(10))
        background = rounded(variant, dp(32).toFloat())
        contentDescription = context.getString(R.string.floating_restore)
        isFocusable = true
        setOnClickListener { onMinimize() }
    }
    private var minimized = false
    private var showingFullLyrics = false
    private var activeRange: IntRange? = null
    private var activeFilledEnd: Int = -1
    private var chromeAlpha = 1f
    private var idleAnimator: ValueAnimator? = null
    private val idleTimeoutMs = 5_000L
    private val idleRunnable = Runnable { animateChromeAlpha(0.2f) }
    private lateinit var headerRow: LinearLayout
    private lateinit var footerRow: LinearLayout
    private var edges = 0
    private var moving = false
    private var scaling = false
    private var dragged = false
    private var lastX = 0f
    private var lastY = 0f
    private var downX = 0f
    private var downY = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (!minimized) onScale(detector.scaleFactor)
                return true
            }
        },
    ).apply { isQuickScaleEnabled = false }

    init {
        elevation = dp(8).toFloat()
        background = frostedPanel(dp(24).toFloat())
        clipToOutline = true
        setPadding(dp(10), dp(8), dp(10), dp(8))
        headerRow = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        val titles = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(4), 0)
            addView(heading)
            addView(detail)
        }
        headerRow.addView(titles, LinearLayout.LayoutParams(0, dp(52), 1f))
        headerRow.addView(control("−", R.string.floating_minimize, onMinimize))
        headerRow.addView(control("×", R.string.floating_hide, onClose))
        column.addView(headerRow)
        column.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        column.addView(credits, LinearLayout.LayoutParams(-1, -2))
        footerRow = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        footerRow.addView(
            label(10f, muted).apply { setText(R.string.floating_gesture_hint) },
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        footerRow.addView(mode)
        footerRow.addView(expand)
        column.addView(footerRow)
        addView(column, LayoutParams(-1, -1))
        addView(bubble, LayoutParams(-1, -1))
        bubble.visibility = GONE
        scheduleIdleFade()
    }

    private fun label(size: Float, color: Int) = TextView(context).apply {
        textSize = size
        setTextColor(color)
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        includeFontPadding = false
    }

    private fun rounded(color: Int, radius: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
        setStroke(dp(1), primary and 0x00FFFFFF or 0x55000000)
    }

    private fun control(glyph: String, description: Int, action: () -> Unit) =
        label(22f, primary).apply {
            text = glyph
            contentDescription = context.getString(description)
            tooltipText = contentDescription
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            background = RippleDrawable(
                ColorStateList.valueOf(0x33F2ADC6),
                null,
                rounded(Color.WHITE, dp(24).toFloat()),
            )
            isFocusable = true
            setOnClickListener { action() }
        }

    fun setAlbumColors(colors: ColorScheme) {
        val replacements = mapOf(primary to colors.primary.toArgb(),
            ink to colors.onSurface.toArgb(), muted to colors.onSurfaceVariant.toArgb())
        primary = colors.primary.toArgb()
        ink = colors.onSurface.toArgb()
        muted = colors.onSurfaceVariant.toArgb()
        surface = colors.surface.toArgb()
        variant = colors.surfaceVariant.toArgb()
        fun recolor(group: ViewGroup) {
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                if (child is TextView) {
                    replacements[child.currentTextColor]?.let(child::setTextColor)
                    (child.background as? RippleDrawable)?.setColor(
                        ColorStateList.valueOf(primary and 0x00FFFFFF or 0x33000000))
                }
                if (child is ViewGroup) recolor(child)
            }
        }
        recolor(column)
        bubble.background = rounded(variant, dp(32).toFloat())
        background = if (minimized) rounded(variant, dp(32).toFloat()) else frostedPanel(dp(24).toFloat())
        applyChromeAlpha(chromeAlpha)
        activeRange = null
        activeFilledEnd = -1
        invalidate()
    }

    fun setMode(minimized: Boolean, expanded: Boolean, full: Boolean) {
        this.minimized = minimized
        showingFullLyrics = full
        column.visibility = if (minimized) GONE else VISIBLE
        bubble.visibility = if (minimized) VISIBLE else GONE
        setPadding(
            if (minimized) 0 else dp(10),
            if (minimized) 0 else dp(8),
            if (minimized) 0 else dp(10),
            if (minimized) 0 else dp(8),
        )
        background = if (minimized) rounded(variant, dp(32).toFloat()) else frostedPanel(dp(24).toFloat())
        if (minimized) {
            removeCallbacks(idleRunnable)
            applyChromeAlpha(1f)
        } else {
            applyChromeAlpha(chromeAlpha)
            scheduleIdleFade()
        }
        verse.textSize = if (expanded) 30f else 24f
        verse.setTextColor(if (full) ink else primary)
        expand.text = if (expanded) "⤡" else "⤢"
        expand.contentDescription = context.getString(
            if (expanded) R.string.floating_contract else R.string.floating_expand
        )
        mode.contentDescription = context.getString(
            if (full) R.string.floating_synced else R.string.floating_full
        )
        expand.tooltipText = expand.contentDescription
        mode.tooltipText = mode.contentDescription
        mode.isSelected = full
        mode.alpha = if (full) 1f else .65f
        followActiveVerse()
    }

    fun render(
        title: String,
        subtitle: String,
        lyrics: CharSequence,
        resetScroll: Boolean,
        highlightedRange: IntRange? = null,
        credit: LyricsCredit? = null,
        charProgress: Float? = null,
    ) {
        heading.text = title
        detail.text = subtitle
        credits.visibility = if (credit == null) GONE else VISIBLE
        credits.text = credit?.let {
            val provider = context.getString(R.string.lyrics_from_provider, it.providerName)
            val contributor = context.getString(R.string.lyrics_submitted_by, it.contributorName)
            SpannableString("$provider · $contributor").apply {
                setSpan(URLSpan(it.providerUrl), 0, provider.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(URLSpan(it.contributorUrl), provider.length + 3, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        } ?: ""
        val changed = !TextUtils.equals(verse.text, lyrics)
        val range = highlightedRange?.takeIf { it.first >= 0 && it.last < lyrics.length && !it.isEmpty() }
        val filledEnd = when {
            range != null && charProgress != null ->
                (range.first + charProgress.toInt()).coerceIn(range.first, range.last + 1)
            range != null -> range.last + 1
            charProgress != null -> charProgress.toInt().coerceIn(0, lyrics.length)
            else -> -1
        }
        val activeChanged = range != activeRange || filledEnd != activeFilledEnd
        val hasAccentFill = range != null || filledEnd >= 0
        verse.setTextColor(if (hasAccentFill) muted else if (showingFullLyrics) ink else primary)
        if (changed) {
            verse.setText(lyrics, TextView.BufferType.SPANNABLE)
            if (resetScroll) scroll.scrollTo(0, 0)
        }
        if (changed || activeChanged) {
            val text = verse.text as? Spannable
            text?.getSpans(0, text.length, ForegroundColorSpan::class.java)?.forEach { text.removeSpan(it) }
            text?.getSpans(0, text.length, StyleSpan::class.java)?.forEach { text.removeSpan(it) }
            if (range != null) {
                if (range.first > 0) {
                    text?.setSpan(ForegroundColorSpan(primary), 0, range.first, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                val end = filledEnd.coerceIn(range.first, range.last + 1)
                if (end > range.first) {
                    text?.setSpan(ForegroundColorSpan(primary), range.first, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    text?.setSpan(StyleSpan(Typeface.BOLD), range.first, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            } else if (filledEnd > 0) {
                text?.setSpan(ForegroundColorSpan(primary), 0, filledEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                text?.setSpan(StyleSpan(Typeface.BOLD), 0, filledEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            activeRange = range
            activeFilledEnd = filledEnd
            followActiveVerse()
        }
    }

    private fun followActiveVerse() {
        val range = activeRange ?: return
        verse.post {
            verse.doOnLayout {
                if (activeRange != range || minimized || !showingFullLyrics) return@doOnLayout
                val layout = verse.layout ?: return@doOnLayout
                val line = layout.getLineForOffset(range.first.coerceAtMost(verse.text.length))
                val top = verse.top + verse.totalPaddingTop + layout.getLineTop(line)
                val maximum = (verse.height - scroll.height).coerceAtLeast(0)
                scroll.smoothScrollTo(0, (top - scroll.height / 3).coerceIn(0, maximum))
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        followActiveVerse()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (!minimized) {
            wakeFromIdle()
            scaleDetector.onTouchEvent(event)
        }
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            downX = event.rawX
            downY = event.rawY
            lastX = downX
            lastY = downY
            dragged = false
            scaling = false
            edges = if (minimized) 0 else {
                (if (event.x < dp(12)) 1 else 0) or
                    (if (event.x > width - dp(12)) 2 else 0) or
                    (if (event.y < dp(8)) 4 else 0) or
                    (if (event.y > height - dp(12)) 8 else 0)
            }
            moving = minimized || (edges == 0 && event.y < dp(60) && event.x < width - dp(110))
        }
        if (!minimized && event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            scaling = true
            val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
        }
        if (scaling) {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                scaling = false
                onGestureEnd()
            }
            return true
        }
        if (moving || edges != 0) {
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.rawX - downX) > slop || abs(event.rawY - downY) > slop) dragged = true
                    if (dragged) {
                        val dx = (event.rawX - lastX).toInt()
                        val dy = (event.rawY - lastY).toInt()
                        if (edges != 0) onResize(edges, dx, dy) else onMove(dx, dy)
                        lastX = event.rawX
                        lastY = event.rawY
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (minimized && !dragged) bubble.performClick()
                    onGestureEnd()
                }
                MotionEvent.ACTION_CANCEL -> onGestureEnd()
            }
            return true
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(idleRunnable)
        idleAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    internal fun setIdleForTest(idle: Boolean) {
        removeCallbacks(idleRunnable)
        idleAnimator?.cancel()
        applyChromeAlpha(if (idle) 0.2f else 1f)
    }

    internal fun currentChromeAlphaForTest(): Float = chromeAlpha

    private fun wakeFromIdle() {
        removeCallbacks(idleRunnable)
        if (chromeAlpha < 1f) animateChromeAlpha(1f)
        scheduleIdleFade()
    }

    private fun scheduleIdleFade() {
        removeCallbacks(idleRunnable)
        if (!minimized) postDelayed(idleRunnable, idleTimeoutMs)
    }

    private fun animateChromeAlpha(target: Float) {
        idleAnimator?.cancel()
        idleAnimator = ValueAnimator.ofFloat(chromeAlpha, target).apply {
            duration = 280L
            addUpdateListener { applyChromeAlpha(it.animatedValue as Float) }
            start()
        }
    }

    private fun applyChromeAlpha(alpha: Float) {
        chromeAlpha = alpha.coerceIn(0.2f, 1f)
        if (!minimized) {
            background?.alpha = (chromeAlpha * 255).toInt()
            headerRow.alpha = chromeAlpha
            footerRow.alpha = chromeAlpha
            credits.alpha = chromeAlpha
            verse.alpha = 1f
            scroll.alpha = 1f
        }
    }

    private fun frostedPanel(radius: Float): Drawable =
        FrostedPanelDrawable(surface, variant, primary, radius, dp(1).toFloat(), dark)

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private class FrostedPanelDrawable(
        private val surfaceColor: Int,
        private val variantColor: Int,
        private val accentColor: Int,
        private val radius: Float,
        private val borderWidth: Float,
        private val dark: Boolean,
    ) : Drawable() {
        private var currentAlpha = 255
        private val rect = RectF()
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = borderWidth
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            rect.set(b)
            val w = rect.width()
            val h = rect.height()
            fillPaint.shader = LinearGradient(
                0f, 0f, w, h,
                surfaceColor, variantColor, Shader.TileMode.CLAMP,
            )
            fillPaint.alpha = currentAlpha
            canvas.drawRoundRect(rect, radius, radius, fillPaint)

            val glowColor = (accentColor and 0x00FFFFFF) or (if (dark) 0x38000000 else 0x26000000)
            glowPaint.shader = RadialGradient(
                w * 0.22f, h * 0.16f, maxOf(w, h) * 0.85f,
                glowColor, Color.TRANSPARENT, Shader.TileMode.CLAMP,
            )
            glowPaint.alpha = currentAlpha
            canvas.drawRoundRect(rect, radius, radius, glowPaint)

            val sheenTop = if (dark) 0x14FFFFFF else 0x55FFFFFF
            sheenPaint.shader = LinearGradient(
                0f, 0f, w * 0.6f, h * 0.55f,
                sheenTop, Color.TRANSPARENT, Shader.TileMode.CLAMP,
            )
            sheenPaint.alpha = currentAlpha
            canvas.drawRoundRect(rect, radius, radius, sheenPaint)

            val half = borderWidth * 0.5f
            rect.inset(half, half)
            val borderStart = (accentColor and 0x00FFFFFF) or 0x66000000
            val borderEnd = if (dark) 0x22FFFFFF else 0x44FFFFFF
            borderPaint.shader = LinearGradient(
                0f, 0f, w, h, borderStart, borderEnd, Shader.TileMode.CLAMP,
            )
            borderPaint.alpha = currentAlpha
            canvas.drawRoundRect(rect, radius, radius, borderPaint)
        }

        override fun setAlpha(alpha: Int) {
            currentAlpha = alpha.coerceIn(0, 255)
            invalidateSelf()
        }

        override fun getAlpha(): Int = currentAlpha
        override fun setColorFilter(colorFilter: ColorFilter?) {
            fillPaint.colorFilter = colorFilter
            glowPaint.colorFilter = colorFilter
            sheenPaint.colorFilter = colorFilter
            borderPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
