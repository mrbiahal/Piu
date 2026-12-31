package com.mera.assistant

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.UpdateAppearance
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object Look {
    val BG = Color.parseColor("#131314"); val CARD = Color.parseColor("#1E1F20")
    val BLUE = Color.parseColor("#4285F4"); val PURPLE = Color.parseColor("#9B72CB"); val CORAL = Color.parseColor("#D96570")
    val TEXT = Color.parseColor("#E3E3E3"); val HINT = Color.parseColor("#8E918F")
    val RING = intArrayOf(BLUE, PURPLE, CORAL, PURPLE, BLUE)
    private var face: Typeface? = null
    fun font(c: Context): Typeface = face ?: (try {
        Typeface.Builder(c.assets, "jakarta.ttf").setFontVariationSettings("'wght' 500").build()
    } catch (e: Exception) { null } ?: Typeface.SANS_SERIF).also { face = it }
    fun alpha(color: Int, a: Float) = Color.argb((a * 255).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    val moving get() = ValueAnimator.areAnimatorsEnabled()
    /** 0..1, har ms millisecond mein ek chakkar */
    fun phase(ms: Long) = if (moving) (SystemClock.uptimeMillis() % ms) / ms.toFloat() else 0f
}

/** dampingRatio 0.6, stiffness 300 */
class Spring(var x: Float = 0f) {
    private var v = 0f; var to = x
    fun step(dt: Float) {
        repeat(2) { val h = dt / 2; v += (-300f * (x - to) - 2 * 0.6f * sqrt(300f) * v) * h; x += v * h }
    }
    companion object {
        val curve = TimeInterpolator { t ->
            val s = t * 0.7f; val w = sqrt(300f); val d = w * 0.8f
            if (t >= 1f) 1f else 1f - exp(-0.6f * w * s) * (cos(d * s) + 0.75f * sin(d * s))
        }
    }
}

/** Jab tak dikhe tab tak hi har frame banata hai */
abstract class Moving(c: Context, a: AttributeSet? = null) : View(c, a) {
    protected val dp = resources.displayMetrics.density
    protected val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var last = 0L
    abstract fun paintFrame(k: Canvas, dt: Float)
    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        paintFrame(canvas, min((now - last) / 1000f, 0.032f)); last = now
        if (Look.moving && isShown) postInvalidateOnAnimation()
    }
}

/** Screen ke kinaron par ghoomti roshni */
class EdgeGlow(c: Context) : Moving(c) {
    private var shader: SweepGradient? = null
    private val m = Matrix(); private val r = RectF()
    init { paint.style = Paint.Style.STROKE }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { shader = SweepGradient(w / 2f, h / 2f, Look.RING, null) }
    override fun paintFrame(k: Canvas, dt: Float) {
        val s = shader ?: return
        m.setRotate(Look.phase(4000) * 360, width / 2f, height / 2f); s.setLocalMatrix(m); paint.shader = s
        for (n in 0..12) {
            val wide = if (n == 12) 4f else 28f - n * 2; val a = if (n == 12) 255 else 5 + n * 2
            paint.strokeWidth = wide * dp; paint.alpha = a
            val i = wide * dp / 2; r.set(i, i, width - i, height - i); k.drawRoundRect(r, 30 * dp, 30 * dp, paint)
        }
    }
}

/** Piu ka apna nishaan: heera. Sochte waqt ghoomta aur dhadakta hai. */
class Gem(c: Context, a: AttributeSet? = null) : Moving(c, a) {
    var thinking = false; set(v) { field = v; invalidate() }
    private val top = Path(); private val low = Path()
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        fun p(path: Path, vararg xy: Float) { path.reset(); for (i in xy.indices step 2) if (i == 0) path.moveTo(xy[0] * w, xy[1] * h) else path.lineTo(xy[i] * w, xy[i + 1] * h); path.close() }
        p(top, .28f, .16f, .72f, .16f, .94f, .42f, .06f, .42f); p(low, .06f, .42f, .94f, .42f, .5f, .92f)
        paint.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), intArrayOf(Look.BLUE, Look.PURPLE, Look.CORAL), null, Shader.TileMode.CLAMP)
    }
    override fun paintFrame(k: Canvas, dt: Float) {
        k.save()
        if (thinking) {
            k.rotate(Look.phase(1600) * 360, width / 2f, height / 2f)
            val s = 0.88f + 0.12f * sin(Look.phase(800) * 2 * PI.toFloat()); k.scale(s, s, width / 2f, height / 2f)
        }
        paint.alpha = 255; k.drawPath(top, paint); paint.alpha = 185; k.drawPath(low, paint); k.restore()
    }
}

/** Awaaz ke saath uchhalti chaar pattiyan */
class Bars(c: Context) : Moving(c) {
    var level = 0f
    var talking = false; set(v) { field = v; invalidate() }
    private val s = List(4) { Spring(0.1f) }
    private val colors = intArrayOf(Look.BLUE, Look.PURPLE, Look.CORAL, Look.PURPLE)
    private val shape = floatArrayOf(.65f, 1f, .85f, .55f); private val r = RectF()
    override fun paintFrame(k: Canvas, dt: Float) {
        val t = SystemClock.uptimeMillis() / 1000f
        val bw = 7 * dp; val gap = 7 * dp; var x = 4 * dp
        for (i in 0..3) {
            val breathe = 0.10f + 0.05f * sin(t * 3 + i)
            val loud = if (talking) 0.35f + 0.3f * sin(t * (7 + i * 2.3f) + i * 1.7f) else level
            s[i].to = breathe + loud.coerceAtLeast(0f) * shape[i] * 0.85f; s[i].step(dt)
            val h = (s[i].x.coerceIn(0.08f, 1f) * height).coerceAtLeast(bw)
            paint.color = colors[i]; r.set(x, (height - h) / 2, x + bw, (height + h) / 2); k.drawRoundRect(r, bw / 2, bw / 2, paint)
            x += bw + gap
        }
        level *= 0.92f
    }
}

/** Chamakta gola: home screen aur mic button */
class Orb(c: Context, a: AttributeSet? = null) : Moving(c, a) {
    var live = false; set(v) { field = v; invalidate() }
    var level = 0f; var talking = false; var base = 1f
    private val size = Spring(1f)
    private val colors = intArrayOf(Look.BLUE, Look.PURPLE, Look.CORAL)
    private val blobs = arrayOfNulls<RadialGradient>(3)
    private val mic = c.getDrawable(R.drawable.ic_mic)!!.mutate().also { it.setTint(Color.WHITE) }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val r = min(w, h) * 0.36f
        for (i in 0..2) blobs[i] = RadialGradient(0f, 0f, r, intArrayOf(colors[i], Look.alpha(colors[i], .55f), Look.alpha(colors[i], 0f)), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
    }
    override fun paintFrame(k: Canvas, dt: Float) {
        val r = min(width, height) * 0.36f; val a = Look.phase(if (live) 2200L else 6000L) * 2 * PI.toFloat()
        val t = SystemClock.uptimeMillis() / 1000f
        size.to = 1f + if (talking) 0.10f + 0.10f * sin(t * 9) else level * 0.32f
        size.step(dt); level *= 0.92f; k.save(); k.scale(size.x * base, size.x * base, width / 2f, height / 2f)
        for (i in 0..2) {
            val b = a + i * 2.094f; k.save()
            k.translate(width / 2f + cos(b) * r * .22f, height / 2f + sin(b) * r * .22f)
            val s = 0.95f + 0.07f * sin(a * 2 + i * 2); k.scale(s, 2 - s - 0.03f)
            paint.shader = blobs[i]; k.drawCircle(0f, 0f, r, paint); k.restore()
        }
        val m = (min(width, height) * .15f).toInt()
        mic.setBounds(width / 2 - m, height / 2 - m, width / 2 + m, height / 2 + m); mic.draw(k); k.restore()
    }
}

/** Har naya shabd dheere se ubharta hai */
class WordText(c: Context) : TextView(c) {
    private class Fade(val born: Long) : CharacterStyle(), UpdateAppearance {
        override fun updateDrawState(p: TextPaint) {
            val a = ((SystemClock.uptimeMillis() - born) / 150f).coerceIn(0f, 1f); p.color = Look.alpha(p.color, a)
        }
    }
    private class Word(val from: Int, val to: Int, val born: Long)
    private val words = ArrayList<Word>(); private var now = ""; private var last = 0L
    fun show(full: String) {
        if (full == now) return
        if (now.isEmpty() || !full.startsWith(now)) { words.clear(); now = ""; last = 0 }
        val t = SystemClock.uptimeMillis()
        for (m in Regex("\\S+").findAll(full, now.length)) {
            last = maxOf(t, last + 35); words.add(Word(m.range.first, m.range.last + 1, last))
        }
        now = full
        if (!Look.moving) { text = full; return }
        val s = SpannableString(full)
        for (w in words) if (t - w.born < 150) s.setSpan(Fade(w.born), w.from, w.to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        text = s
    }
    override fun onDraw(k: Canvas) { super.onDraw(k); if (SystemClock.uptimeMillis() - last < 200) postInvalidateOnAnimation() }
}

/** Gol kone wala card: ghoomti outline, sochte waqt chamak, aur narmi se badhti oonchai */
@SuppressLint("ViewConstructor")
class Sheet(c: Context) : LinearLayout(c) {
    private val dp = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val line = Paint(Paint.ANTI_ALIAS_FLAG); private val shine = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF(); private val m = Matrix(); private val clip = Path()
    private var ring: SweepGradient? = null
    var thinking = false; set(v) { field = v; invalidate() }
    private var tall = 0; private var goal = 0; private var grow: ValueAnimator? = null

    init { orientation = VERTICAL; setWillNotDraw(false); fill.color = Look.BG; line.style = Paint.Style.STROKE; line.strokeWidth = 1.6f * dp }

    override fun onMeasure(w: Int, h: Int) {
        // Khidki ki purani oonchai se bandhe bina asli oonchai naapo, warna neeche ki patti dab jati hai
        super.onMeasure(w, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val want = measuredHeight
        if (goal == 0 || !Look.moving) { goal = want; tall = want }
        else if (want != goal) {
            goal = want; grow?.cancel()
            grow = ValueAnimator.ofInt(tall, want).setDuration(260).also { it.addUpdateListener { a -> tall = a.animatedValue as Int; requestLayout() }; it.start() }
        }
        setMeasuredDimension(measuredWidth, tall)
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        ring = SweepGradient(w / 2f, h / 2f, Look.RING, null)
        r.set(dp, dp, w - dp, h - dp); clip.reset(); clip.addRoundRect(r, 28 * dp, 28 * dp, Path.Direction.CW)
        shine.shader = LinearGradient(0f, 0f, w * .35f, w * .35f, intArrayOf(0, 0x26FFFFFF, 0), null, Shader.TileMode.CLAMP)
    }
    override fun dispatchDraw(k: Canvas) {
        k.drawRoundRect(r, 28 * dp, 28 * dp, fill)
        k.save(); k.clipPath(clip); super.dispatchDraw(k)
        if (thinking && Look.moving) {
            m.setTranslate(-width * .5f + Look.phase(1500) * width * 2f, 0f); shine.shader?.setLocalMatrix(m); k.drawRect(r, shine)
        }
        k.restore()
        ring?.let { m.setRotate(Look.phase(4000) * 360, width / 2f, height / 2f); it.setLocalMatrix(m); line.shader = it }
        k.drawRoundRect(r, 28 * dp, 28 * dp, line)
        if (Look.moving && isShown) postInvalidateOnAnimation()
    }
}

/** Lamba jawab screen ke 45% tak badhta hai, phir scroll hota hai */
class Tall(c: Context) : ScrollView(c) {
    override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec((resources.displayMetrics.heightPixels * .45f).toInt(), MeasureSpec.AT_MOST))
}

interface OverlayEvents { fun typed(s: String); fun typing(); fun mic(); fun live(); fun screen(); fun close(); fun tap(); fun shrink(); val mini: Boolean }

/** Kisi bhi app ke upar tairta panel */
@SuppressLint("ClickableViewAccessibility")
class Overlay(private val c: Context, private val on: OverlayEvents) {
    private class Parts(val edge: EdgeGlow, val root: FrameLayout, val sheet: Sheet, val gem: Gem, val bars: Bars, val you: TextView,
                        val answer: WordText, val scroll: Tall, val box: EditText, val orb: Orb, val lp: WindowManager.LayoutParams, val ball: Orb, val bl: WindowManager.LayoutParams) { var glow = false; var small = false }
    private var p: Parts? = null
    private val wm = c.getSystemService(WindowManager::class.java)
    private val dp = c.resources.displayMetrics.density
    private fun d(x: Int) = (x * dp).toInt()

    private fun buzz(strong: Boolean) = try {
        c.getSystemService(Vibrator::class.java).vibrate(
            if (strong) VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK) else VibrationEffect.createOneShot(18, 50))
    } catch (e: Exception) { }

    private fun open(): Parts? {
        p?.let { return it }
        if (!Settings.canDrawOverlays(c)) return null
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val full = WindowManager.LayoutParams.MATCH_PARENT
        val edge = EdgeGlow(c)
        val el = WindowManager.LayoutParams(full, full, type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT)
        // Android 0.8 se zyada gaadhi khidki ke neeche ki app ko chhoone nahi deta
        el.alpha = 0.8f
        if (Build.VERSION.SDK_INT >= 30) { el.fitInsetsTypes = 0; el.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        else el.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES

        val font = Look.font(c)
        fun text(v: TextView, size: Float, color: Int) = v.also { it.textSize = size; it.setTextColor(color); it.typeface = font }
        fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
        val wrap = LinearLayout.LayoutParams.WRAP_CONTENT
        val sheet = Sheet(c); sheet.setPadding(d(18), d(14), d(18), d(14))

        val gem = Gem(c); val bars = Bars(c)
        val x = text(TextView(c), 20f, Look.HINT); x.text = "✕"; x.gravity = Gravity.CENTER; x.contentDescription = "Band karein"; x.setOnClickListener { on.close() }
        val head = LinearLayout(c); head.gravity = Gravity.CENTER_VERTICAL
        val down = text(TextView(c), 22f, Look.HINT); down.text = "⌄"; down.gravity = Gravity.CENTER; down.contentDescription = "Chhota karein, baat chalti rahegi"
        down.setOnClickListener { on.shrink(); p?.let { place(it, true) } }
        head.addView(gem, lp(d(28), d(28)))
        head.addView(bars, lp(0, d(40), 1f).also { it.marginStart = d(16) }); head.addView(down, lp(d(48), d(48))); head.addView(x, lp(d(48), d(48)))
        sheet.addView(head)

        val you = text(TextView(c), 15f, Look.HINT)
        val answer = WordText(c); text(answer, 18f, Look.TEXT); answer.setLineSpacing(0f, 1.2f); answer.visibility = View.GONE
        val inner = LinearLayout(c); inner.orientation = LinearLayout.VERTICAL
        inner.addView(you); inner.addView(answer, lp(full, wrap).also { it.topMargin = d(6) })
        val scroll = Tall(c); scroll.isVerticalScrollBarEnabled = false; scroll.addView(inner)
        sheet.addView(scroll, lp(full, wrap).also { it.topMargin = d(4) })

        val box = EditText(c); text(box, 16f, Look.TEXT); box.setHintTextColor(Look.HINT); box.hint = "Kuch bhi poochhein..."
        box.background = null; box.maxLines = 3; box.setPadding(d(16), 0, d(4), 0)
        box.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; box.imeOptions = EditorInfo.IME_ACTION_SEND
        val eye = ImageView(c); eye.setImageResource(R.drawable.ic_screen); eye.setPadding(d(12), d(12), d(12), d(12))
        eye.contentDescription = "Ye screen samjhao"; eye.setOnClickListener { on.screen() }
        val orb = Orb(c); orb.contentDescription = "Bolein. Daba kar rakhein to lagatar baat"; orb.setOnClickListener { on.mic() }; orb.setOnLongClickListener { on.live(); true }
        val pill = LinearLayout(c); pill.gravity = Gravity.CENTER_VERTICAL; pill.setBackgroundResource(R.drawable.pill)
        pill.addView(box, lp(0, d(52), 1f)); pill.addView(eye, lp(d(48), d(48))); pill.addView(orb, lp(d(52), d(52)))
        sheet.addView(pill, lp(full, wrap).also { it.topMargin = d(12) })
        sheet.setOnClickListener { on.tap() }

        val root = FrameLayout(c); root.setPadding(d(12), d(12), d(12), d(12)); root.clipToPadding = false; root.addView(sheet)
        val l = WindowManager.LayoutParams(full, WindowManager.LayoutParams.WRAP_CONTENT, type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        l.gravity = Gravity.BOTTOM; @Suppress("DEPRECATION") run { l.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE }

        val ball = Orb(c); ball.base = .78f; ball.contentDescription = "Piu. Chhune par panel, daba kar rakhne par band"
        val bl = WindowManager.LayoutParams(d(96), d(96), type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        bl.gravity = Gravity.TOP or Gravity.START
        val sw = c.resources.displayMetrics.widthPixels; val sh = c.resources.displayMetrics.heightPixels
        if (ballX < 0) { ballX = sw - d(98); ballY = (sh * .62f).toInt() }
        bl.x = ballX.coerceIn(0, sw - d(96)); bl.y = ballY.coerceIn(0, sh - d(96))
        val n = Parts(edge, root, sheet, gem, bars, you, answer, scroll, box, orb, l, ball, bl)
        drag(n)
        box.setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_DOWN) { focus(n, true); glow(n, false); on.typing() }; false }
        box.setOnEditorActionListener { _, _, _ -> val s = box.text.toString().trim(); if (s.isNotEmpty()) { box.setText(""); focus(n, false); on.typed(s) }; true }
        n.small = on.mini && !force
        try { wm.addView(edge, el); if (n.small) wm.addView(ball, bl) else wm.addView(root, l) } catch (e: Exception) { try { wm.removeView(edge) } catch (x: Exception) { }; return null }
        edge.alpha = 0f; edge.visibility = View.INVISIBLE
        p = n; buzz(true)
        if (Look.moving) {
            rise(n)
        }
        return n
    }

    private var ballX = -1; private var ballY = 0; private var force = false
    val small get() = p?.small == true

    private fun rise(n: Parts) {
        if (!Look.moving) return
        if (n.small) { n.ball.scaleX = 0f; n.ball.scaleY = 0f; n.ball.animate().scaleX(1f).scaleY(1f).setDuration(600).setInterpolator(Spring.curve).start() }
        else { n.sheet.translationY = 260 * dp; n.sheet.alpha = 0f; n.sheet.animate().alpha(1f).translationY(0f).setDuration(700).setInterpolator(Spring.curve).start() }
    }

    /** Panel aur chhote gole ke beech badlo; baat chalti rehti hai */
    private fun place(n: Parts, small: Boolean) {
        if (n.small == small) return
        focus(n, false)
        try {
            if (small) { wm.removeViewImmediate(n.root); wm.addView(n.ball, n.bl) } else { wm.removeViewImmediate(n.ball); wm.addView(n.root, n.lp) }
            n.small = small; rise(n)
        } catch (e: Exception) { }
    }

    /** Jab likha dikhna zaroori ho (emergency, rokne wala button): poora panel */
    fun big() { val n = p; if (n != null) place(n, false) else { force = true; try { open() } finally { force = false } } }

    private fun drag(n: Parts) {
        var dx = 0f; var dy = 0f; var x0 = 0; var y0 = 0; var moved = false; var held = false
        val hold = Runnable { held = true; buzz(true); on.close() }
        n.ball.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; x0 = n.bl.x; y0 = n.bl.y; moved = false; held = false; v.postDelayed(hold, 600) }
                MotionEvent.ACTION_MOVE -> {
                    val mx = (e.rawX - dx).toInt(); val my = (e.rawY - dy).toInt()
                    if (!moved && mx * mx + my * my > d(8) * d(8)) { moved = true; v.removeCallbacks(hold) }
                    if (moved && !held) { n.bl.x = x0 + mx; n.bl.y = y0 + my; ballX = n.bl.x; ballY = n.bl.y; try { wm.updateViewLayout(v, n.bl) } catch (x: Exception) { } }
                }
                MotionEvent.ACTION_UP -> { v.removeCallbacks(hold); if (!moved && !held) place(n, false) }
                MotionEvent.ACTION_CANCEL -> v.removeCallbacks(hold)
            }
            true
        }
    }

    private fun focus(n: Parts, yes: Boolean) {
        val f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (yes == (n.lp.flags and f == 0)) return
        n.lp.flags = if (yes) n.lp.flags and f.inv() else n.lp.flags or f
        val im = c.getSystemService(InputMethodManager::class.java)
        if (!yes) im.hideSoftInputFromWindow(n.box.windowToken, 0)
        try { wm.updateViewLayout(n.root, n.lp) } catch (e: Exception) { return }
        if (yes) n.box.postDelayed({ n.box.requestFocus(); im.showSoftInput(n.box, 0) }, 120)
    }

    private fun calm(n: Parts, think: Boolean) { n.gem.thinking = think; n.sheet.thinking = think; n.bars.talking = false; n.bars.level = 0f; n.ball.talking = false; n.ball.live = true }
    private fun said(n: Parts, s: String) { n.you.text = s; n.you.visibility = if (s.isEmpty()) View.GONE else View.VISIBLE }

    /** Kinaron ki roshni sirf tab jab Piu sun, soch ya bol rahi ho */
    private fun glow(n: Parts, on: Boolean) {
        if (n.glow == on) return
        n.glow = on; n.edge.animate().cancel()
        if (on) n.edge.visibility = View.VISIBLE
        if (!Look.moving) { n.edge.alpha = if (on) 1f else 0f; if (!on) n.edge.visibility = View.INVISIBLE; return }
        n.edge.animate().alpha(if (on) 1f else 0f).setDuration(300).withEndAction { if (!n.glow) n.edge.visibility = View.INVISIBLE }.start()
    }

    fun listening(live: Boolean) { val n = open() ?: return; glow(n, true); focus(n, false); calm(n, false); said(n, if (live) "Sun rahi hoon... (lagatar baat)" else "Boliye..."); n.answer.visibility = View.GONE; n.answer.show(""); n.orb.live = true }
    fun level(rms: Float) { p?.let { val v = ((rms + 2) / 12).coerceIn(0f, 1f); it.bars.level = maxOf(it.bars.level, v); it.ball.level = maxOf(it.ball.level, v) } }
    fun user(s: String) { said(open() ?: return, s) }
    fun thinking() { val n = open() ?: return; glow(n, true); calm(n, true); n.orb.live = false }
    fun answer(s: String, talk: Boolean = true) {
        val n = open() ?: return
        if (n.answer.visibility != View.VISIBLE) { n.answer.visibility = View.VISIBLE; buzz(false) }
        glow(n, talk); calm(n, false); n.bars.talking = talk; n.ball.talking = talk; n.orb.live = false; n.answer.show(s)
        n.scroll.post { n.scroll.smoothScrollTo(0, n.answer.bottom) }
    }
    fun quiet() { p?.let { it.bars.talking = false; it.ball.talking = false; glow(it, false) } }
    /** Screenshot lete waqt khud ko chhupana */
    fun vanish(yes: Boolean) { p?.let { val v = if (yes) View.INVISIBLE else View.VISIBLE; focus(it, false); it.root.visibility = v; it.ball.visibility = v; it.edge.visibility = if (it.glow) v else View.INVISIBLE } }

    fun hide() {
        val n = p ?: return; p = null
        fun gone() { for (v in listOf(n.edge, if (n.small) n.ball else n.root)) try { wm.removeViewImmediate(v) } catch (e: Exception) { } }
        focus(n, false)
        if (!Look.moving) { gone(); return }
        n.edge.animate().alpha(0f).setDuration(200).start()
        if (n.small) { n.ball.setOnTouchListener(null); n.ball.animate().scaleX(0f).scaleY(0f).setInterpolator(null).setDuration(200).withEndAction { gone() }.start(); return }
        n.sheet.animate().alpha(0f).translationY(160 * dp).setInterpolator(null).setDuration(220).withEndAction { gone() }.start()
    }
}
