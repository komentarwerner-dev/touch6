package de.touch6.springboard.calculator

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs

enum class Op(val symbol: String, val prec: Int, val rightAssoc: Boolean = false) {
    ADD("+", 1), SUB("−", 1), MUL("×", 2), DIV("÷", 2), POW("^", 3, rightAssoc = true), ROOT("ʸ√", 3, rightAssoc = true), EE("EE", 4);

    fun apply(a: Double, b: Double): Double = when (this) {
        ADD -> a + b
        SUB -> a - b
        MUL -> a * b
        DIV -> a / b
        POW -> Math.pow(a, b)
        ROOT -> Math.pow(a, 1.0 / b)
        EE -> a * Math.pow(10.0, b)
    }
}

/**
 * Rechenwerk mit Punkt-vor-Strich und Klammern (zwei Stapel).
 * Wie beim Original zeigt jede Operatortaste sofort das Zwischenergebnis.
 */
class CalcEngine {
    private val values = ArrayDeque<Double>()
    private val ops = ArrayDeque<Op?>() // null = offene Klammer

    var entry: String? = "0"; private set      // gerade getippte Zahl (oder null)
    var shown: Double = 0.0; private set       // angezeigter Wert, wenn nicht getippt wird
    var activeOp: Op? = null; private set      // hervorgehobene Operatortaste
    var memory: Double = 0.0; private set
    var error = false; private set
    private var lastOp: Op? = null             // für wiederholtes "="
    private var lastOperand = 0.0

    val current: Double get() = entry?.replace(',', '.')?.toDoubleOrNull() ?: shown
    val isTyping: Boolean get() = entry != null && entry != "0"
    val openParens: Int get() = ops.count { it == null }

    fun digit(d: Char, maxDigits: Int) {
        if (error) clearAll()
        activeOp = null
        val e = entry
        if (e == null || e == "0" && d != ',') {
            entry = if (d == ',') "0," else d.toString()
            return
        }
        if (d == ',' && ',' in e) return
        if (e.count { it.isDigit() } >= maxDigits) return
        entry = e + d
    }

    fun setValue(v: Double) {
        if (error) return
        shown = v; entry = null
        checkError()
    }

    fun negate() {
        val e = entry
        if (e != null && e != "0") entry = if (e.startsWith("-")) e.drop(1) else "-$e"
        else setValue(-current)
    }

    fun percent() = setValue(current / 100.0)

    fun operator(op: Op) {
        if (error) return
        if (activeOp != null && entry == null) {
            // Operator nur austauschen
            if (ops.isNotEmpty() && ops.last() != null) { ops.removeLast(); pushOp(op) }
            activeOp = op
            return
        }
        values.addLast(current)
        pushOp(op)
        shown = values.last()
        entry = null
        activeOp = op
        lastOp = null
        checkError()
    }

    private fun pushOp(op: Op) {
        while (ops.isNotEmpty()) {
            val top = ops.last() ?: break
            if (top.prec > op.prec || (top.prec == op.prec && !op.rightAssoc)) reduce() else break
        }
        ops.addLast(op)
    }

    private fun reduce() {
        val op = ops.removeLast() ?: return
        val b = values.removeLast()
        val a = values.removeLastOrNull() ?: 0.0
        values.addLast(op.apply(a, b))
    }

    fun openParen() {
        if (error) return
        ops.addLast(null)
        activeOp = null
        entry = "0"
    }

    fun closeParen() {
        if (error || openParens == 0) return
        values.addLast(current)
        while (ops.isNotEmpty() && ops.last() != null) reduce()
        if (ops.isNotEmpty()) ops.removeLast()
        shown = values.removeLast()
        entry = null
        activeOp = null
        checkError()
    }

    fun equals() {
        if (error) return
        if (ops.isEmpty() && values.isEmpty()) {
            // "=" wiederholen: letzte Rechnung noch einmal anwenden
            lastOp?.let { setValue(it.apply(current, lastOperand)) }
            return
        }
        val operand = current
        lastOperand = operand
        lastOp = ops.lastOrNull()
        values.addLast(operand)
        while (ops.isNotEmpty()) {
            if (ops.last() == null) ops.removeLast() else reduce()
        }
        shown = values.removeLastOrNull() ?: operand
        values.clear()
        entry = null
        activeOp = null
        checkError()
    }

    /** "C" löscht nur die Eingabe, "AC" alles. */
    fun clear() {
        if (isTyping) { entry = "0" } else clearAll()
    }

    fun clearAll() {
        values.clear(); ops.clear()
        entry = "0"; shown = 0.0; activeOp = null; error = false; lastOp = null
    }

    fun memoryClear() { memory = 0.0 }
    fun memoryAdd() { memory += current; entry = null; shown = current }
    fun memorySub() { memory -= current; entry = null; shown = current }
    fun memoryRecall() { setValue(memory); activeOp = null }

    private fun checkError() {
        if (shown.isNaN() || shown.isInfinite()) error = true
    }

    /** Text für die Anzeige, mit deutschen Trennzeichen. */
    fun display(maxDigits: Int): String {
        if (error) return "Fehler"
        val e = entry
        return if (e != null) groupTyping(e) else format(shown, maxDigits)
    }

    companion object {
        fun format(v: Double, maxDigits: Int): String {
            if (v == 0.0) return "0"
            val a = abs(v)
            val limit = Math.pow(10.0, maxDigits.toDouble())
            if (a >= limit || a < Math.pow(10.0, -(maxDigits - 1).toDouble())) {
                val s = String.format(java.util.Locale.GERMANY, "%.${(maxDigits - 4).coerceAtLeast(1)}e", v)
                val mant = s.substringBefore('e').trimEnd('0').trimEnd(',')
                val exp = s.substringAfter('e').trimStart('+').let { it.toInt().toString() }
                return "${mant}e$exp"
            }
            val bd = BigDecimal(v).round(MathContext(maxDigits)).stripTrailingZeros()
            return groupTyping(bd.toPlainString().replace('.', ','))
        }

        private fun groupTyping(s: String): String {
            val neg = s.startsWith("-")
            val body = if (neg) s.drop(1) else s
            val intPart = body.substringBefore(',')
            val frac = if (',' in body) "," + body.substringAfter(',') else ""
            val grouped = intPart.reversed().chunked(3).joinToString(".").reversed()
            return (if (neg) "-" else "") + grouped + frac
        }
    }
}
