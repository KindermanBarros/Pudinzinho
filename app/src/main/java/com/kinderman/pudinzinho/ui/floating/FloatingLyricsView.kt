package com.kinderman.pudinzinho.ui.floating

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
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
        background = rounded(surface, dp(24).toFloat())
        clipToOutline = true
        setPadding(dp(10), dp(8), dp(10), dp(8))
        val header = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        val titles = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(4), 0)
            addView(heading)
            addView(detail)
        }
        header.addView(titles, LinearLayout.LayoutParams(0, dp(52), 1f))
        header.addView(control("−", R.string.floating_minimize, onMinimize))
        header.addView(control("×", R.string.floating_hide, onClose))
        column.addView(header)
        column.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        column.addView(credits, LinearLayout.LayoutParams(-1, -2))
        val footer = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        footer.addView(
            label(10f, muted).apply { setText(R.string.floating_gesture_hint) },
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        footer.addView(mode)
        footer.addView(expand)
        column.addView(footer)
        addView(column, LayoutParams(-1, -1))
        addView(bubble, LayoutParams(-1, -1))
        bubble.visibility = GONE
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
        background = rounded(if (minimized) variant else surface,
            dp(if (minimized) 32 else 24).toFloat())
        activeRange = null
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
        background = rounded(if (minimized) variant else surface, dp(if (minimized) 32 else 24).toFloat())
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
        val activeChanged = range != activeRange
        verse.setTextColor(if (range != null) muted else if (showingFullLyrics) ink else primary)
        if (changed) {
            verse.setText(lyrics, TextView.BufferType.SPANNABLE)
            if (resetScroll) scroll.scrollTo(0, 0)
        }
        if (changed || activeChanged) {
            val text = verse.text as? Spannable
            text?.getSpans(0, text.length, ForegroundColorSpan::class.java)?.forEach { text.removeSpan(it) }
            text?.getSpans(0, text.length, StyleSpan::class.java)?.forEach { text.removeSpan(it) }
            range?.let {
                text?.setSpan(ForegroundColorSpan(primary), it.first, it.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                text?.setSpan(StyleSpan(Typeface.BOLD), it.first, it.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            activeRange = range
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
        if (!minimized) scaleDetector.onTouchEvent(event)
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

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
