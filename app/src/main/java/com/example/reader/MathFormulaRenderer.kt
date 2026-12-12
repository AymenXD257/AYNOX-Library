package com.example.reader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp

/**
 * Lightweight, zero-dependency LaTeX / TeX formula formatter for Compose [AnnotatedString].
 * Converts inline (`$...$`, `\(...\)`) and display (`$$...$$`, `\[...\]`) mathematics into
 * readable Unicode mathematical notation with real superscript/subscript baseline shifts while
 * fast-pathing plain prose in O(1) without allocations.
 */
object MathFormulaRenderer {

  private val SYMBOL_COMMANDS: Map<String, String> =
    mapOf(
      // Lowercase Greek
      "alpha" to "α",
      "beta" to "β",
      "gamma" to "γ",
      "delta" to "δ",
      "epsilon" to "ε",
      "varepsilon" to "ε",
      "zeta" to "ζ",
      "eta" to "η",
      "theta" to "θ",
      "vartheta" to "ϑ",
      "iota" to "ι",
      "kappa" to "κ",
      "lambda" to "λ",
      "mu" to "μ",
      "nu" to "ν",
      "xi" to "ξ",
      "pi" to "π",
      "varpi" to "ϖ",
      "rho" to "ρ",
      "varrho" to "ϱ",
      "sigma" to "σ",
      "varsigma" to "ς",
      "tau" to "τ",
      "upsilon" to "υ",
      "phi" to "φ",
      "varphi" to "φ",
      "chi" to "χ",
      "psi" to "ψ",
      "omega" to "ω",
      // Uppercase Greek
      "Gamma" to "Γ",
      "Delta" to "Δ",
      "Theta" to "Θ",
      "Lambda" to "Λ",
      "Xi" to "Ξ",
      "Pi" to "Π",
      "Sigma" to "Σ",
      "Upsilon" to "Υ",
      "Phi" to "Φ",
      "Psi" to "Ψ",
      "Omega" to "Ω",
      // Sets & special letters
      "ell" to "ℓ",
      "hbar" to "ℏ",
      "imath" to "ı",
      "jmath" to "ȷ",
      "wp" to "℘",
      "Re" to "ℜ",
      "Im" to "ℑ",
      "aleph" to "ℵ",
      "infty" to "∞",
      "partial" to "∂",
      "nabla" to "∇",
      "R" to "ℝ",
      "N" to "ℕ",
      "Z" to "ℤ",
      "Q" to "ℚ",
      "C" to "ℂ",
      "K" to "𝕂",
      // Big operators & relations
      "sum" to "∑",
      "prod" to "∏",
      "coprod" to "∐",
      "int" to "∫",
      "iint" to "∬",
      "iiint" to "∭",
      "oint" to "∮",
      "bigcup" to "⋃",
      "bigcap" to "⋂",
      "bigvee" to "⋁",
      "bigwedge" to "⋀",
      "bigoplus" to "⊕",
      "bigotimes" to "⊗",
      // Comparison & equivalence
      "le" to "≤",
      "leq" to "≤",
      "leqslant" to "≤",
      "ge" to "≥",
      "geq" to "≥",
      "geqslant" to "≥",
      "ne" to "≠",
      "neq" to "≠",
      "approx" to "≈",
      "equiv" to "≡",
      "sim" to "∼",
      "simeq" to "≃",
      "cong" to "≅",
      "propto" to "∝",
      "ll" to "≪",
      "gg" to "≫",
      "prec" to "≺",
      "succ" to "≻",
      // Arrows
      "to" to "→",
      "rightarrow" to "→",
      "longrightarrow" to "⟶",
      "gets" to "←",
      "leftarrow" to "←",
      "longleftarrow" to "⟵",
      "leftrightarrow" to "↔",
      "longleftrightarrow" to "⟷",
      "mapsto" to "↦",
      "longmapsto" to "⟼",
      "Rightarrow" to "⇒",
      "Longrightarrow" to "⟹",
      "Leftarrow" to "⇐",
      "Leftrightarrow" to "⇔",
      "Longleftrightarrow" to "⟺",
      "iff" to "⇔",
      "implies" to "⇒",
      "impliedby" to "⇐",
      // Logic & Sets
      "forall" to "∀",
      "exists" to "∃",
      "nexists" to "∄",
      "in" to "∈",
      "notin" to "∉",
      "ni" to "∋",
      "subset" to "⊂",
      "subseteq" to "⊆",
      "subsetneq" to "⊊",
      "supset" to "⊃",
      "supseteq" to "⊇",
      "cup" to "∪",
      "cap" to "∩",
      "setminus" to "∖",
      "emptyset" to "∅",
      "varnothing" to "∅",
      "neg" to "¬",
      "lnot" to "¬",
      "land" to "∧",
      "wedge" to "∧",
      "lor" to "∨",
      "vee" to "∨",
      // Arithmetic & Geometry
      "times" to "×",
      "cdot" to "·",
      "div" to "÷",
      "pm" to "±",
      "mp" to "∓",
      "ast" to "∗",
      "star" to "⋆",
      "circ" to "∘",
      "bullet" to "•",
      "oplus" to "⊕",
      "otimes" to "⊗",
      "perp" to "⊥",
      "parallel" to "∥",
      "angle" to "∠",
      "triangle" to "△",
      "square" to "□",
      "mid" to "∣",
      "nmid" to "∤",
      "dots" to "…",
      "ldots" to "…",
      "cdots" to "⋯",
      "vdots" to "⋮",
      "ddots" to "⋱",
      "prime" to "′",
      "quad" to "  ",
      "qquad" to "    ",
      " " to " ",
    )

  private val BLACKBOARD_CHARS: Map<Char, String> =
    mapOf(
      'N' to "ℕ",
      'Z' to "ℤ",
      'Q' to "ℚ",
      'R' to "ℝ",
      'C' to "ℂ",
      'K' to "𝕂",
      'P' to "ℙ",
      'E' to "𝔼",
      'F' to "𝔽",
      'H' to "ℍ",
      '1' to "𝟙",
    )

  private val NAMED_FUNCTIONS =
    setOf(
      "sin", "cos", "tan", "cot", "sec", "csc",
      "arcsin", "arccos", "arctan",
      "sinh", "cosh", "tanh",
      "ln", "log", "exp", "lim", "limsup", "liminf",
      "sup", "inf", "max", "min", "argmax", "argmin",
      "det", "dim", "ker", "deg", "gcd", "lcm", "mod", "pmod",
      "card", "rg", "tr", "Vect", "Id", "Im", "Re",
    )

  private val TOKEN_DELIMITER_REGEX = Regex("""(\$\$|\$|\\\[|\\\]|\\\(|\\\)|\\begin\{(?:equation\*?|align\*?|aligned|gather\*?)\})""")

  fun containsMath(text: String): Boolean {
    if (text.isEmpty()) return false
    return '$' in text ||
      text.contains("\\(") ||
      text.contains("\\[") ||
      text.contains("\\frac") ||
      text.contains("\\dfrac") ||
      text.contains("\\sum") ||
      text.contains("\\int") ||
      text.contains("\\begin{")
  }

  fun isStandaloneDisplayFormula(text: String): Boolean {
    val t = text.trim()
    return (t.startsWith("$$") && t.endsWith("$$") && t.length > 4) ||
      (t.startsWith("\\[") && t.endsWith("\\]") && t.length > 4)
  }

  fun formatToPlainMath(text: String): String {
    if (!containsMath(text)) return text
    return formatToAnnotatedString(
      text = text,
      baseFontSizeSp = 16f,
      mathTextColor = Color.Unspecified,
      displayBgColor = Color.Unspecified,
    ).text
  }

  fun formatToAnnotatedString(
    text: String,
    baseFontSizeSp: Float,
    mathTextColor: Color,
    displayBgColor: Color,
  ): AnnotatedString {
    if (!containsMath(text)) return AnnotatedString(text)
    val scriptSize = (baseFontSizeSp * 0.74f).coerceAtLeast(9f).sp

    return buildAnnotatedString {
      var cursor = 0
      val len = text.length
      while (cursor < len) {
        val nextMatch = TOKEN_DELIMITER_REGEX.find(text, cursor)
        if (nextMatch == null) {
          append(text.substring(cursor))
          break
        }
        val delimStart = nextMatch.range.first
        val delim = nextMatch.value

        // Check escaped '\$'
        if (delim == "$" && delimStart > 0 && text[delimStart - 1] == '\\') {
          if (delimStart - 1 > cursor) append(text.substring(cursor, delimStart - 1))
          append('$')
          cursor = delimStart + 1
          continue
        }

        if (delimStart > cursor) {
          append(text.substring(cursor, delimStart))
        }

        val contentStart = nextMatch.range.last + 1
        when {
          delim == "$$" -> {
            val closeIdx = text.indexOf("$$", contentStart)
            if (closeIdx > contentStart) {
              val expr = text.substring(contentStart, closeIdx)
              appendMathSegment(expr, isDisplay = true, scriptSize = scriptSize, mathTextColor = mathTextColor, displayBgColor = displayBgColor)
              cursor = closeIdx + 2
            } else {
              append("$$")
              cursor = contentStart
            }
          }
          delim == "\\[" -> {
            val closeIdx = text.indexOf("\\]", contentStart)
            if (closeIdx > contentStart) {
              val expr = text.substring(contentStart, closeIdx)
              appendMathSegment(expr, isDisplay = true, scriptSize = scriptSize, mathTextColor = mathTextColor, displayBgColor = displayBgColor)
              cursor = closeIdx + 2
            } else {
              append("\\[")
              cursor = contentStart
            }
          }
          delim == "\\(" -> {
            val closeIdx = text.indexOf("\\)", contentStart)
            if (closeIdx > contentStart) {
              val expr = text.substring(contentStart, closeIdx)
              appendMathSegment(expr, isDisplay = false, scriptSize = scriptSize, mathTextColor = mathTextColor, displayBgColor = displayBgColor)
              cursor = closeIdx + 2
            } else {
              append("\\(")
              cursor = contentStart
            }
          }
          delim.startsWith("\\begin{") -> {
            val envName = delim.removePrefix("\\begin{").removeSuffix("}")
            val endTag = "\\end{$envName}"
            val closeIdx = text.indexOf(endTag, contentStart)
            if (closeIdx > contentStart) {
              val expr = text.substring(contentStart, closeIdx)
              appendMathSegment(expr, isDisplay = true, scriptSize = scriptSize, mathTextColor = mathTextColor, displayBgColor = displayBgColor)
              cursor = closeIdx + endTag.length
            } else {
              append(delim)
              cursor = contentStart
            }
          }
          delim == "$" -> {
            val closeIdx = findClosingSingleDollar(text, contentStart)
            if (closeIdx > contentStart && closeIdx - contentStart <= 600) {
              val expr = text.substring(contentStart, closeIdx)
              appendMathSegment(expr, isDisplay = false, scriptSize = scriptSize, mathTextColor = mathTextColor, displayBgColor = displayBgColor)
              cursor = closeIdx + 1
            } else {
              append('$')
              cursor = contentStart
            }
          }
          else -> {
            append(delim)
            cursor = contentStart
          }
        }
      }
    }
  }

  private fun findClosingSingleDollar(text: String, start: Int): Int {
    var i = start
    while (i < text.length) {
      val ch = text[i]
      if (ch == '\n') return -1
      if (ch == '$' && (i == 0 || text[i - 1] != '\\')) {
        if (i + 1 < text.length && text[i + 1] == '$') {
          i += 2
          continue
        }
        return i
      }
      i++
    }
    return -1
  }

  private fun AnnotatedString.Builder.appendMathSegment(
    rawExpr: String,
    isDisplay: Boolean,
    scriptSize: androidx.compose.ui.unit.TextUnit,
    mathTextColor: Color,
    displayBgColor: Color,
  ) {
    val style =
      SpanStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = if (isDisplay) FontWeight.Medium else FontWeight.Normal,
        color = mathTextColor,
        background = if (isDisplay) displayBgColor else Color.Unspecified,
      )
    withStyle(style) {
      renderExpression(rawExpr.trim(), scriptSize = scriptSize, scriptDepth = 0)
    }
  }

  private fun AnnotatedString.Builder.renderExpression(
    expr: String,
    scriptSize: androidx.compose.ui.unit.TextUnit,
    scriptDepth: Int,
  ) {
    var i = 0
    val n = expr.length
    while (i < n) {
      val ch = expr[i]
      when {
        ch == '\\' -> {
          if (i + 1 >= n) {
            i++
            continue
          }
          val next = expr[i + 1]
          when (next) {
            '\\' -> {
              append('\n')
              i += 2
            }
            ',', ';', ':' -> {
              append(' ')
              i += 2
            }
            '!' -> i += 2
            '{', '}', '$', '%', '&', '#' -> {
              append(next)
              i += 2
            }
            '|' -> {
              append("‖")
              i += 2
            }
            else if next.isLetter() -> {
              var end = i + 1
              while (end < n && expr[end].isLetter()) end++
              val cmd = expr.substring(i + 1, end)
              i = handleCommand(cmd, expr, end, scriptSize, scriptDepth)
            }
            else -> {
              append(next)
              i += 2
            }
          }
        }
        ch == '^' || ch == '_' -> {
          val isSuper = ch == '^'
          var nextIdx = skipSpaces(expr, i + 1)
          if (nextIdx >= n) {
            i++
            continue
          }
          val (scriptContent, afterIdx) = readScriptArgument(expr, nextIdx)
          if (scriptDepth == 0) {
            withStyle(
              SpanStyle(
                fontSize = scriptSize,
                baselineShift = if (isSuper) BaselineShift.Superscript else BaselineShift.Subscript,
                fontStyle = FontStyle.Normal,
              ),
            ) {
              renderExpression(scriptContent, scriptSize = scriptSize, scriptDepth = 1)
            }
          } else {
            renderExpression(scriptContent, scriptSize = scriptSize, scriptDepth = scriptDepth + 1)
          }
          i = afterIdx
        }
        ch == '{' -> {
          val (inner, afterIdx) = readBraceGroup(expr, i)
          renderExpression(inner, scriptSize = scriptSize, scriptDepth = scriptDepth)
          i = afterIdx
        }
        ch == '}' -> i++
        ch == '-' -> {
          append('−')
          i++
        }
        ch == '&' -> {
          append("  ")
          i++
        }
        ch.isWhitespace() -> {
          if (i == 0 || !expr[i - 1].isWhitespace()) append(' ')
          i++
        }
        else -> {
          append(ch)
          i++
        }
      }
    }
  }

  private fun AnnotatedString.Builder.handleCommand(
    cmd: String,
    expr: String,
    afterCmd: Int,
    scriptSize: androidx.compose.ui.unit.TextUnit,
    scriptDepth: Int,
  ): Int {
    when (cmd) {
      "left", "right", "big", "Big", "bigg", "Bigg", "displaystyle", "textstyle" -> {
        return afterCmd
      }
      "frac", "dfrac", "tfrac", "cfrac" -> {
        val (num, afterNum) = readBraceGroupOrToken(expr, afterCmd)
        val (den, afterDen) = readBraceGroupOrToken(expr, afterNum)
        val wrapNum = needsFractionParens(num)
        val wrapDen = needsFractionParens(den) || den.length >= 2 && den.any { it == '(' || it == '^' || it == '_' }
        if (wrapNum) append('(')
        renderExpression(num, scriptSize, scriptDepth)
        if (wrapNum) append(')')
        append('/')
        if (wrapDen) append('(')
        renderExpression(den, scriptSize, scriptDepth)
        if (wrapDen) append(')')
        return afterDen
      }
      "binom", "dbinom", "tbinom" -> {
        val (top, afterTop) = readBraceGroupOrToken(expr, afterCmd)
        val (bot, afterBot) = readBraceGroupOrToken(expr, afterTop)
        append("C(")
        renderExpression(top, scriptSize, scriptDepth)
        append(", ")
        renderExpression(bot, scriptSize, scriptDepth)
        append(')')
        return afterBot
      }
      "sqrt" -> {
        var pos = skipSpaces(expr, afterCmd)
        if (pos < expr.length && expr[pos] == '[') {
          val closeBracket = expr.indexOf(']', pos + 1)
          if (closeBracket > pos) {
            val rootOrder = expr.substring(pos + 1, closeBracket).trim()
            if (scriptDepth == 0) {
              withStyle(SpanStyle(fontSize = scriptSize, baselineShift = BaselineShift.Superscript)) {
                renderExpression(rootOrder, scriptSize, scriptDepth + 1)
              }
            } else {
              append(rootOrder)
            }
            pos = closeBracket + 1
          }
        }
        val (radicand, afterRad) = readBraceGroupOrToken(expr, pos)
        append('√')
        val wrap = radicand.length > 1 && !radicand.startsWith("\\")
        if (wrap) append('(')
        renderExpression(radicand, scriptSize, scriptDepth)
        if (wrap) append(')')
        return afterRad
      }
      "mathbb" -> {
        val (arg, afterArg) = readBraceGroupOrToken(expr, afterCmd)
        val mapped = arg.trim().singleOrNull()?.let { BLACKBOARD_CHARS[it] }
        if (mapped != null) append(mapped) else renderExpression(arg, scriptSize, scriptDepth)
        return afterArg
      }
      "text", "textrm", "textup", "mathrm", "operatorname", "mathbf", "boldsymbol", "mathcal", "mathscr" -> {
        val (arg, afterArg) = readBraceGroupOrToken(expr, afterCmd)
        if (cmd == "text" || cmd == "textrm" || cmd == "mathrm" || cmd == "operatorname") {
          withStyle(SpanStyle(fontFamily = FontFamily.SansSerif, fontStyle = FontStyle.Normal)) {
            append(arg)
          }
        } else if (cmd == "mathbf" || cmd == "boldsymbol") {
          withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
            renderExpression(arg, scriptSize, scriptDepth)
          }
        } else {
          renderExpression(arg, scriptSize, scriptDepth)
        }
        return afterArg
      }
      "overline", "bar" -> {
        val (arg, afterArg) = readBraceGroupOrToken(expr, afterCmd)
        renderExpression(arg, scriptSize, scriptDepth)
        append('\u0304')
        return afterArg
      }
      "hat", "widehat" -> {
        val (arg, afterArg) = readBraceGroupOrToken(expr, afterCmd)
        renderExpression(arg, scriptSize, scriptDepth)
        append('\u0302')
        return afterArg
      }
      "vec", "overrightarrow" -> {
        val (arg, afterArg) = readBraceGroupOrToken(expr, afterCmd)
        renderExpression(arg, scriptSize, scriptDepth)
        append('\u20D7')
        return afterArg
      }
      "tilde", "widetilde" -> {
        val (arg, afterArg) = readBraceGroupOrToken(expr, afterCmd)
        renderExpression(arg, scriptSize, scriptDepth)
        append('\u0303')
        return afterArg
      }
      "pmod" -> {
        val (arg, afterArg) = readBraceGroupOrToken(expr, afterCmd)
        append(" (mod ")
        renderExpression(arg, scriptSize, scriptDepth)
        append(')')
        return afterArg
      }
    }

    val sym = SYMBOL_COMMANDS[cmd]
    if (sym != null) {
      append(sym)
      return afterCmd
    }

    if (cmd in NAMED_FUNCTIONS) {
      withStyle(SpanStyle(fontFamily = FontFamily.SansSerif, fontStyle = FontStyle.Normal)) {
        append(cmd)
      }
      return afterCmd
    }

    append(cmd)
    return afterCmd
  }

  private fun needsFractionParens(part: String): Boolean {
    val t = part.trim()
    if (t.length <= 1) return false
    var depth = 0
    for (ch in t) {
      when (ch) {
        '{', '(' -> depth++
        '}', ')' -> depth--
        '+', '-', ' ' -> if (depth == 0) return true
      }
    }
    return false
  }

  private fun skipSpaces(s: String, start: Int): Int {
    var i = start
    while (i < s.length && s[i].isWhitespace()) i++
    return i
  }

  private fun readBraceGroup(s: String, openIdx: Int): Pair<String, Int> {
    if (openIdx >= s.length || s[openIdx] != '{') return "" to openIdx
    var depth = 0
    var i = openIdx
    while (i < s.length) {
      val ch = s[i]
      if (ch == '\\' && i + 1 < s.length) {
        i += 2
        continue
      }
      if (ch == '{') depth++
      else if (ch == '}') {
        depth--
        if (depth == 0) {
          return s.substring(openIdx + 1, i) to (i + 1)
        }
      }
      i++
    }
    return s.substring(openIdx + 1) to s.length
  }

  private fun readBraceGroupOrToken(s: String, startIdx: Int): Pair<String, Int> {
    val pos = skipSpaces(s, startIdx)
    if (pos >= s.length) return "" to pos
    if (s[pos] == '{') return readBraceGroup(s, pos)
    if (s[pos] == '\\') {
      var end = pos + 1
      while (end < s.length && s[end].isLetter()) end++
      if (end == pos + 1 && end < s.length) end++
      return s.substring(pos, end) to end
    }
    return s.substring(pos, pos + 1) to (pos + 1)
  }

  private fun readScriptArgument(s: String, pos: Int): Pair<String, Int> {
    if (pos >= s.length) return "" to pos
    if (s[pos] == '{') return readBraceGroup(s, pos)
    if (s[pos] == '\\') {
      var end = pos + 1
      while (end < s.length && s[end].isLetter()) end++
      if (end == pos + 1 && end < s.length) end++
      return s.substring(pos, end) to end
    }
    return s.substring(pos, pos + 1) to (pos + 1)
  }
}
