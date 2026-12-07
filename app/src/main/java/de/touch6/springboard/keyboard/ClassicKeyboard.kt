package de.touch6.springboard.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.PopupWindow

/** Tastatur im klassischen Stil: QWERTZ mit Umlauten, Zahlen- und Symbolebene, Lupen-Vorschau. */
class ClassicKeyboard : InputMethodService() {
    private var view: KeyboardView? = null

    override fun onCreateInputView(): View = KeyboardView(this).also { view = it }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        view?.configure(info)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        view?.hidePreview()
        super.onFinishInputView(finishingInput)
    }

    // ---- Aktionen ----

    fun type(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    fun delete() {
        val ic = currentInputConnection ?: return
        val sel = ic.getSelectedText(0)
        if (!sel.isNullOrEmpty()) ic.commitText("", 1)
        else {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        }
    }

    fun enter() {
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val multi = ((info?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        val noEnter = ((info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        if (!multi && !noEnter && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else {
            ic.commitText("\n", 1)
        }
    }

    /** Doppel-Leertaste → Punkt und Leerzeichen. */
    fun space(): Boolean {
        val ic = currentInputConnection ?: return false
        val before = ic.getTextBeforeCursor(2, 0)?.toString() ?: ""
        if (before.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit()) {
            ic.deleteSurroundingText(1, 0)
            ic.commitText(". ", 1)
            return true
        }
        ic.commitText(" ", 1)
        return false
    }

    /** Satzanfang? Dann großschreiben. */
    fun wantsCaps(): Boolean {
        val ic = currentInputConnection ?: return false
        val info = currentInputEditorInfo ?: return false
        if (info.inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
        return ic.getCursorCapsMode(info.inputType) != 0
    }

    fun nextKeyboard() {
        if (!switchToNextInputMethod(false)) {
            getSystemService(android.view.inputmethod.InputMethodManager::class.java).showInputMethodPicker()
        }
    }

    fun click() {
        getSystemService(AudioManager::class.java)?.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, 0.6f)
    }
}

private enum class Kind { CHAR, SHIFT, DELETE, MODE, SPACE, ENTER, GLOBE }

private class Key(val label: String, val kind: Kind, val weight: Float = 1f, val output: String = label) {
    val rect = RectF()
}

@SuppressLint("ViewConstructor")
private class KeyboardView(private val ime: ClassicKeyboard) : View(ime) {
    private val d = resources.displayMetrics.density
    private fun dp(v: Float) = v * d

    private enum class Layer { LETTERS, NUMBERS, SYMBOLS }
    private var layer = Layer.LETTERS
    private var shift = false
    private var capsLock = false
    private var lastShiftTap = 0L
    private var enterLabel = "Return"
    private var enterBlue = false
    private var showGlobe = true

    private var rows: List<List<Key>> = emptyList()
    private val pressed = HashMap<Int, Key>()
    private val handler = Handler(Looper.getMainLooper())
    private var repeatDelete: Runnable? = null

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 70, 76, 88) }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val bgPaint = Paint()

    init {
        isHapticFeedbackEnabled = true
        buildRows()
    }

    fun configure(info: EditorInfo) {
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        val multi = (info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        enterLabel = if (multi) "Return" else when (action) {
            EditorInfo.IME_ACTION_GO -> "Los"
            EditorInfo.IME_ACTION_SEARCH -> "Suchen"
            EditorInfo.IME_ACTION_SEND -> "Senden"
            EditorInfo.IME_ACTION_DONE -> "Fertig"
            EditorInfo.IME_ACTION_NEXT -> "Weiter"
            else -> "Return"
        }
        enterBlue = !multi && action in setOf(EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_SEND)
        showGlobe = ime.shouldOfferSwitchingToNextInputMethod()
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        layer = if (cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE) Layer.NUMBERS else Layer.LETTERS
        capsLock = false
        shift = ime.wantsCaps()
        buildRows(); layoutKeys(); invalidate()
    }

    private fun buildRows() {
        fun chars(s: String) = s.map { Key(it.toString(), Kind.CHAR) }
        val bottom = buildList {
            add(Key(if (layer == Layer.LETTERS) ".?123" else "ABC", Kind.MODE, 1.3f))
            if (showGlobe) add(Key("globe", Kind.GLOBE, 1.1f))
            add(Key("Leerzeichen", Kind.SPACE, if (showGlobe) 4.8f else 5.9f, " "))
            add(Key(enterLabel, Kind.ENTER, 2.2f))
        }
        rows = when (layer) {
            Layer.LETTERS -> listOf(
                chars("qwertzuiopü"),
                chars("asdfghjklöä"),
                listOf(Key("shift", Kind.SHIFT, 1.4f)) + chars("yxcvbnm") + Key("del", Kind.DELETE, 1.4f),
                bottom,
            )
            Layer.NUMBERS -> listOf(
                chars("1234567890"),
                chars("-/:;()€&@\""),
                listOf(Key("#+=", Kind.MODE, 1.4f, "#+=")) + chars(".,?!'").map { Key(it.label, Kind.CHAR, 1.36f) } + Key("del", Kind.DELETE, 1.4f),
                bottom,
            )
            Layer.SYMBOLS -> listOf(
                chars("[]{}#%^*+="),
                chars("_\\|~<>$£¥•"),
                listOf(Key("123", Kind.MODE, 1.4f, "123")) + chars(".,?!'").map { Key(it.label, Kind.CHAR, 1.36f) } + Key("del", Kind.DELETE, 1.4f),
                bottom,
            )
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, dp(4 * 54f + 10f).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        bgPaint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(),
            Color.rgb(205, 210, 218), Color.rgb(160, 168, 180), Shader.TileMode.CLAMP)
        layoutKeys()
    }

    private fun layoutKeys() {
        if (width == 0) return
        val padX = dp(3f)
        val gapX = dp(5f)
        val rowH = dp(54f)
        val keyH = dp(43f)
        val top = dp(8f)
        rows.forEachIndexed { r, row ->
            val y = top + r * rowH
            // Reihe 2 der Buchstaben ist bei 11 Tasten gleich breit – Einheit aus der längsten Reihe
            val unit = (width - padX * 2 - gapX * 10) / 11f
            val total = row.sumOf { it.weight.toDouble() }.toFloat() * unit + gapX * (row.size - 1)
            val stretch = if (r == rows.lastIndex || row.any { it.kind == Kind.SHIFT || it.kind == Kind.DELETE || it.kind == Kind.MODE })
                (width - padX * 2 - gapX * (row.size - 1)) / (row.sumOf { it.weight.toDouble() }.toFloat() * unit) else 1f
            var x = if (stretch == 1f) (width - total) / 2 else padX
            row.forEach { k ->
                val w = k.weight * unit * stretch
                k.rect.set(x, y, x + w, y + keyH)
                x += w + gapX
            }
        }
    }

    // ---- Zeichnen ----

    override fun onDraw(c: Canvas) {
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        val upper = layer == Layer.LETTERS && (shift || capsLock)
        val radius = dp(5f)
        rows.flatten().forEach { k ->
            val isPressed = pressed.values.contains(k)
            val special = k.kind != Kind.CHAR && k.kind != Kind.SPACE
            val r = k.rect
            c.drawRoundRect(r.left, r.top + dp(1.5f), r.right, r.bottom + dp(1.5f), radius, radius, shadowPaint)
            val (c1, c2) = when {
                k.kind == Kind.ENTER && enterBlue -> Color.rgb(84, 148, 242) to Color.rgb(31, 104, 222)
                k.kind == Kind.SHIFT && capsLock -> Color.rgb(110, 165, 245) to Color.rgb(60, 122, 230)
                k.kind == Kind.SHIFT && shift -> Color.WHITE to Color.rgb(232, 233, 237)
                special && isPressed -> Color.WHITE to Color.rgb(225, 226, 230)
                special -> Color.rgb(168, 176, 188) to Color.rgb(136, 145, 159)
                isPressed -> Color.rgb(200, 204, 212) to Color.rgb(180, 186, 196)
                else -> Color.WHITE to Color.rgb(236, 236, 240)
            }
            keyPaint.shader = LinearGradient(0f, r.top, 0f, r.bottom, c1, c2, Shader.TileMode.CLAMP)
            c.drawRoundRect(r, radius, radius, keyPaint)
            keyPaint.shader = null

            val light = special && !(k.kind == Kind.SHIFT && shift && !capsLock) && !(special && isPressed)
            val ink = if (light) Color.WHITE else Color.rgb(20, 20, 22)
            when (k.kind) {
                Kind.SHIFT -> drawShift(c, r, ink)
                Kind.DELETE -> drawDelete(c, r, ink)
                Kind.GLOBE -> drawGlobe(c, r, ink)
                else -> {
                    val label = if (k.kind == Kind.CHAR && upper) k.label.uppercase() else k.label
                    textPaint.color = ink
                    textPaint.textSize = when {
                        k.kind == Kind.CHAR -> dp(23f)
                        else -> dp(15f)
                    }
                    textPaint.isFakeBoldText = k.kind != Kind.CHAR
                    if (light) textPaint.setShadowLayer(0.1f, 0f, -dp(1f), Color.argb(120, 0, 0, 0)) else textPaint.clearShadowLayer()
                    val y = r.centerY() - (textPaint.descent() + textPaint.ascent()) / 2
                    c.drawText(label, r.centerX(), y, textPaint)
                }
            }
        }
    }

    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun drawShift(c: Canvas, r: RectF, ink: Int) {
        val s = dp(9f)
        val cx = r.centerX(); val cy = r.centerY()
        val p = Path().apply {
            moveTo(cx, cy - s); lineTo(cx + s, cy); lineTo(cx + s * 0.45f, cy); lineTo(cx + s * 0.45f, cy + s * 0.8f)
            lineTo(cx - s * 0.45f, cy + s * 0.8f); lineTo(cx - s * 0.45f, cy); lineTo(cx - s, cy); close()
        }
        glyphPaint.color = ink
        glyphPaint.style = if (shift || capsLock) Paint.Style.FILL else Paint.Style.STROKE
        glyphPaint.strokeWidth = dp(1.6f)
        c.drawPath(p, glyphPaint)
    }

    private fun drawDelete(c: Canvas, r: RectF, ink: Int) {
        val w = dp(22f); val h = dp(15f)
        val l = r.centerX() - w / 2; val t = r.centerY() - h / 2
        val p = Path().apply {
            moveTo(l, t + h / 2); lineTo(l + h * 0.55f, t); lineTo(l + w, t); lineTo(l + w, t + h); lineTo(l + h * 0.55f, t + h); close()
        }
        glyphPaint.color = ink; glyphPaint.style = Paint.Style.FILL
        c.drawPath(p, glyphPaint)
        glyphPaint.color = Color.rgb(136, 145, 159); glyphPaint.strokeWidth = dp(1.8f); glyphPaint.style = Paint.Style.STROKE
        val xc = l + w * 0.62f; val yc = t + h / 2; val a = dp(3.5f)
        c.drawLine(xc - a, yc - a, xc + a, yc + a, glyphPaint)
        c.drawLine(xc + a, yc - a, xc - a, yc + a, glyphPaint)
    }

    private fun drawGlobe(c: Canvas, r: RectF, ink: Int) {
        val rad = dp(9f)
        glyphPaint.color = ink; glyphPaint.style = Paint.Style.STROKE; glyphPaint.strokeWidth = dp(1.5f)
        c.drawCircle(r.centerX(), r.centerY(), rad, glyphPaint)
        c.drawOval(r.centerX() - rad * 0.45f, r.centerY() - rad, r.centerX() + rad * 0.45f, r.centerY() + rad, glyphPaint)
        c.drawLine(r.centerX() - rad, r.centerY(), r.centerX() + rad, r.centerY(), glyphPaint)
    }

    // ---- Berührung ----

    private fun keyAt(x: Float, y: Float): Key? {
        val all = rows.flatten()
        all.firstOrNull { it.rect.contains(x, y) }?.let { return it }
        // Lücken zwischen den Tasten der nächsten Taste zuordnen
        return all.minByOrNull {
            val dx = maxOf(it.rect.left - x, 0f, x - it.rect.right)
            val dy = maxOf(it.rect.top - y, 0f, y - it.rect.bottom)
            dx * dx + dy * dy
        }?.takeIf { y >= 0 }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val idx = e.actionIndex
        val id = e.getPointerId(idx)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                // Bei neuem Finger den vorherigen sofort auslösen (schnelles Tippen)
                pressed.keys.toList().forEach { other -> pressed.remove(other)?.let { release(it) } }
                val k = keyAt(e.getX(idx), e.getY(idx)) ?: return true
                pressed[id] = k
                press(k)
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val pid = e.getPointerId(i)
                    val old = pressed[pid] ?: continue
                    if (old.kind != Kind.CHAR) continue
                    val k = keyAt(e.getX(i), e.getY(i)) ?: continue
                    if (k != old && k.kind == Kind.CHAR) { pressed[pid] = k; showPreview(k); invalidate() }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                pressed.remove(id)?.let { release(it) }
            }
            MotionEvent.ACTION_CANCEL -> {
                pressed.clear(); stopRepeat(); hidePreview(); invalidate()
            }
        }
        return true
    }

    private fun press(k: Key) {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        ime.click()
        if (k.kind == Kind.CHAR) showPreview(k)
        if (k.kind == Kind.DELETE) {
            ime.delete()
            val r = object : Runnable {
                override fun run() { ime.delete(); handler.postDelayed(this, 70) }
            }
            repeatDelete = r
            handler.postDelayed(r, 450)
        }
        invalidate()
    }

    private fun release(k: Key) {
        hidePreview(); stopRepeat()
        when (k.kind) {
            Kind.CHAR -> {
                val upper = layer == Layer.LETTERS && (shift || capsLock)
                ime.type(if (upper) k.output.uppercase() else k.output)
                if (shift && !capsLock) shift = false
                // nach Satzzeichen + Leerzeichen zurück zu Buchstaben
                if (layer != Layer.LETTERS && k.output == "'") { layer = Layer.LETTERS; buildRows(); layoutKeys() }
            }
            Kind.SPACE -> {
                ime.space()
                if (layer != Layer.LETTERS) { layer = Layer.LETTERS; buildRows(); layoutKeys() }
                shift = ime.wantsCaps()
            }
            Kind.ENTER -> { ime.enter(); shift = ime.wantsCaps() }
            Kind.DELETE -> if (!capsLock && layer == Layer.LETTERS) shift = ime.wantsCaps()
            Kind.SHIFT -> {
                val now = System.currentTimeMillis()
                when {
                    capsLock -> { capsLock = false; shift = false }
                    now - lastShiftTap < 350 -> { capsLock = true; shift = true }
                    else -> shift = !shift
                }
                lastShiftTap = now
            }
            Kind.MODE -> {
                layer = when (k.output) {
                    "#+=" -> Layer.SYMBOLS
                    "123" -> Layer.NUMBERS
                    else -> if (layer == Layer.LETTERS) Layer.NUMBERS else Layer.LETTERS
                }
                buildRows(); layoutKeys()
            }
            Kind.GLOBE -> ime.nextKeyboard()
        }
        invalidate()
    }

    private fun stopRepeat() {
        repeatDelete?.let { handler.removeCallbacks(it) }
        repeatDelete = null
    }

    // ---- Lupen-Vorschau über der Taste ----

    private var popup: PopupWindow? = null
    private var previewView: PreviewView? = null

    private fun showPreview(k: Key) {
        val upper = layer == Layer.LETTERS && (shift || capsLock)
        val label = if (upper) k.label.uppercase() else k.label
        val pw = (k.rect.width() * 1.5f).toInt().coerceAtLeast(dp(52f).toInt())
        val ph = (k.rect.height() * 2.3f).toInt()
        val v = previewView ?: PreviewView(context).also { previewView = it }
        v.label = label
        v.keyWidth = k.rect.width()
        val p = popup ?: PopupWindow(v, pw, ph, false).apply {
            isClippingEnabled = false
            isTouchable = false
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            animationStyle = 0
        }.also { popup = it }
        val loc = IntArray(2)
        getLocationInWindow(loc)
        val x = (loc[0] + k.rect.centerX() - pw / 2f).toInt()
        val y = (loc[1] + k.rect.bottom - ph).toInt()
        if (p.isShowing) p.update(x, y, pw, ph) else runCatching { p.showAtLocation(this, Gravity.NO_GRAVITY, x, y) }
        v.invalidate()
    }

    fun hidePreview() {
        popup?.takeIf { it.isShowing }?.dismiss()
    }
}

/** Sprechblase mit vergrößertem Buchstaben, die nach unten in die Taste übergeht. */
private class PreviewView(ctx: Context) : View(ctx) {
    var label = ""
    var keyWidth = 0f
    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.argb(140, 60, 66, 78); strokeWidth = 1.2f * d
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; color = Color.rgb(20, 20, 22); textSize = 40f * d
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val bubbleH = h * 0.56f
        val kw = keyWidth
        val kl = (w - kw) / 2; val kr = kl + kw
        val r = 8f * d
        val p = Path().apply {
            moveTo(r, 0f); lineTo(w - r, 0f); quadTo(w, 0f, w, r)
            lineTo(w, bubbleH - r)
            cubicTo(w, bubbleH, kr, bubbleH * 1.05f, kr, bubbleH + 12f * d)
            lineTo(kr, h - 4f * d); quadTo(kr, h, kr - 4f * d, h)
            lineTo(kl + 4f * d, h); quadTo(kl, h, kl, h - 4f * d)
            lineTo(kl, bubbleH + 12f * d)
            cubicTo(kl, bubbleH * 1.05f, 0f, bubbleH, 0f, bubbleH - r)
            lineTo(0f, r); quadTo(0f, 0f, r, 0f); close()
        }
        fill.shader = LinearGradient(0f, 0f, 0f, h, Color.WHITE, Color.rgb(230, 231, 235), Shader.TileMode.CLAMP)
        c.drawPath(p, fill)
        c.drawPath(p, stroke)
        val y = bubbleH / 2 - (text.descent() + text.ascent()) / 2
        c.drawText(label, w / 2, y, text)
    }
}
