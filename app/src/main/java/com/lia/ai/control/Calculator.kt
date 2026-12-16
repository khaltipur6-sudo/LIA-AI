package com.lia.ai.control

import java.math.BigDecimal
import java.math.MathContext

/** Small recursive-descent calculator: + - * / % ^ ( ), sqrt(), and percentages like "20% of 150". */
object Calculator {

    fun tryEvaluate(input: String): String? {
        var s = input.lowercase()
            .replace("×", "*").replace("x", "*").replace("÷", "/")
            .replace("plus", "+").replace("minus", "-")
            .replace("times", "*").replace("multiplied by", "*")
            .replace("divided by", "/").replace("into", "*")
            .replace("what is", "").replace("what's", "").replace("calculate", "")
            .replace("how much is", "").replace("=", "").replace("?", "")
            .replace(",", "").trim()
        s = Regex("(\\d+(?:\\.\\d+)?)\\s*%\\s*of\\s*(\\d+(?:\\.\\d+)?)").replace(s) { "(${it.groupValues[1]}/100*${it.groupValues[2]})" }
        if (s.isBlank() || !s.any { it.isDigit() }) return null
        if (!Regex("^[0-9+\\-*/%^().\\s]*(sqrt\\([^)]*\\))?[0-9+\\-*/%^().\\s]*$").matches(s) && !s.contains("sqrt")) return null
        return try {
            val v = Parser(s).parse()
            if (v.isNaN() || v.isInfinite()) "That isn't a valid number." else format(v)
        } catch (e: Exception) {
            null
        }
    }

    private fun format(v: Double): String {
        if (v == Math.floor(v) && Math.abs(v) < 1e15) return v.toLong().toString()
        return BigDecimal(v).round(MathContext(10)).stripTrailingZeros().toPlainString()
    }

    private class Parser(private val src: String) {
        private var pos = 0
        private val s = src.replace(" ", "")

        fun parse(): Double {
            val v = expr()
            if (pos != s.length) throw IllegalArgumentException("bad")
            return v
        }

        private fun peek(): Char? = if (pos < s.length) s[pos] else null

        private fun expr(): Double {
            var v = term()
            while (true) {
                v = when (peek()) {
                    '+' -> { pos++; v + term() }
                    '-' -> { pos++; v - term() }
                    else -> return v
                }
            }
        }

        private fun term(): Double {
            var v = power()
            while (true) {
                v = when (peek()) {
                    '*' -> { pos++; v * power() }
                    '/' -> { pos++; v / power() }
                    '%' -> { pos++; v % power() }
                    else -> return v
                }
            }
        }

        private fun power(): Double {
            val base = unary()
            if (peek() == '^') {
                pos++
                return Math.pow(base, power())
            }
            return base
        }

        private fun unary(): Double {
            if (peek() == '-') { pos++; return -unary() }
            if (peek() == '+') { pos++; return unary() }
            return atom()
        }

        private fun atom(): Double {
            if (s.startsWith("sqrt(", pos)) {
                pos += 5
                val v = expr()
                expect(')')
                return Math.sqrt(v)
            }
            if (peek() == '(') {
                pos++
                val v = expr()
                expect(')')
                return v
            }
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
            if (start == pos) throw IllegalArgumentException("number expected")
            return s.substring(start, pos).toDouble()
        }

        private fun expect(c: Char) {
            if (peek() != c) throw IllegalArgumentException("expected $c")
            pos++
        }
    }
}
