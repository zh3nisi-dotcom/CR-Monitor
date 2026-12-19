package kz.crmonitor.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView

/** Dark panel design tokens (same family as X-Trail OBD Doctor) and view builders. */
object Ui {
    const val BG = 0xFF0E1216.toInt()
    const val SURFACE = 0xFF161C22.toInt()
    const val SURFACE2 = 0xFF1A2027.toInt()
    const val SURFACE3 = 0xFF202832.toInt()
    const val LINE = 0xFF222A32.toInt()
    const val TEXT = 0xFFE8EDF1.toInt()
    const val MUTED = 0xFF9AA7B2.toInt()
    const val DIM = 0xFF7F8B96.toInt()
    const val ACCENT = 0xFF3CCFAE.toInt()
    const val ACCENT_DARK = 0xFF2A6B5E.toInt()
    const val ON_ACCENT = 0xFF06201A.toInt()
    const val AMBER = 0xFFF0B429.toInt()
    const val RED = 0xFFFF8589.toInt()
    const val BLUE = 0xFF6CB4F0.toInt()
    const val HILITE = 0xFF1D3A33.toInt()
    const val WIN = 0xFF7FE0C8.toInt()
    const val LOSS = 0xFFFF9A9E.toInt()

    fun dp(c: Context, v: Float): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()
    fun dp(c: Context, v: Int): Int = dp(c, v.toFloat())

    fun round(c: Context, color: Int, radiusDp: Float, stroke: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(c, radiusDp).toFloat()
        if (stroke != 0) g.setStroke(dp(c, 1), stroke)
        return g
    }

    fun ripple(c: Context, color: Int, radiusDp: Float, stroke: Int = 0) =
        RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), round(c, color, radiusDp, stroke), null)

    fun text(c: Context, s: CharSequence, sp: Float = 14f, color: Int = TEXT, bold: Boolean = false): TextView {
        val t = TextView(c)
        t.text = s
        t.textSize = sp
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        t.setLineSpacing(0f, 1.12f)
        return t
    }

    fun title(c: Context, s: CharSequence, sp: Float = 18f): TextView {
        val t = text(c, s, sp, TEXT)
        t.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        return t
    }

    fun col(c: Context, gapDp: Int = 0): LinearLayout {
        val l = LinearLayout(c)
        l.orientation = LinearLayout.VERTICAL
        if (gapDp > 0) { l.dividerDrawable = spacer(c, 1, gapDp); l.showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE }
        return l
    }

    fun row(c: Context, gapDp: Int = 0): LinearLayout {
        val l = LinearLayout(c)
        l.orientation = LinearLayout.HORIZONTAL
        l.gravity = Gravity.CENTER_VERTICAL
        if (gapDp > 0) { l.dividerDrawable = spacer(c, gapDp, 1); l.showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE }
        return l
    }

    private fun spacer(c: Context, wDp: Int, hDp: Int): GradientDrawable {
        val g = GradientDrawable(); g.setSize(dp(c, wDp), dp(c, hDp)); g.setColor(0); return g
    }

    fun card(c: Context, padDp: Int = 14, color: Int = SURFACE): LinearLayout {
        val l = col(c)
        l.background = round(c, color, 14f)
        l.setPadding(dp(c, padDp), dp(c, padDp), dp(c, padDp), dp(c, padDp))
        return l
    }

    fun clickable(v: View, c: Context, color: Int = SURFACE, radius: Float = 14f, stroke: Int = 0) {
        v.background = ripple(c, color, radius, stroke)
        v.isClickable = true
        v.isFocusable = true
    }

    fun button(c: Context, label: String, primary: Boolean = true, onClick: () -> Unit): TextView {
        val t = text(c, label, 15f, if (primary) ON_ACCENT else TEXT, true)
        t.gravity = Gravity.CENTER
        t.setPadding(dp(c, 16), dp(c, 11), dp(c, 16), dp(c, 11))
        clickable(t, c, if (primary) ACCENT else SURFACE3, 12f)
        t.setOnClickListener { onClick() }
        return t
    }

    fun chip(c: Context, label: String, selected: Boolean, onClick: () -> Unit): TextView {
        val t = text(c, label, 13.5f, if (selected) ON_ACCENT else TEXT, selected)
        t.gravity = Gravity.CENTER
        t.setPadding(dp(c, 13), dp(c, 7), dp(c, 13), dp(c, 7))
        clickable(t, c, if (selected) ACCENT else SURFACE2, 18f, if (selected) 0 else LINE)
        t.setOnClickListener { onClick() }
        return t
    }

    fun input(c: Context, hint: String, value: String = "", numeric: Boolean = false): EditText {
        val e = EditText(c)
        e.hint = hint
        e.setText(value)
        e.setTextColor(TEXT)
        e.setHintTextColor(DIM)
        e.textSize = 15f
        e.isSingleLine = true
        e.inputType = if (numeric) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        e.background = round(c, SURFACE2, 10f, LINE)
        e.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10))
        return e
    }

    fun spinner(c: Context, items: List<String>, selected: Int, onSelect: (Int) -> Unit): Spinner {
        val s = Spinner(c, Spinner.MODE_DROPDOWN)
        val ad = object : ArrayAdapter<String>(c, android.R.layout.simple_spinner_item, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(TEXT); v.textSize = 15f
                v.setPadding(dp(c, 4), dp(c, 2), dp(c, 4), dp(c, 2))
                return v
            }
            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getDropDownView(position, convertView, parent) as TextView
                v.setTextColor(TEXT); v.textSize = 15f
                v.setBackgroundColor(SURFACE2)
                v.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12))
                return v
            }
        }
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        s.adapter = ad
        s.setPopupBackgroundDrawable(ColorDrawable(SURFACE2))
        s.background = round(c, SURFACE2, 10f, LINE)
        s.setPadding(dp(c, 8), dp(c, 6), dp(c, 8), dp(c, 6))
        if (selected in items.indices) s.setSelection(selected)
        s.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = onSelect(position)
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        return s
    }

    fun switchRow(c: Context, label: String, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val r = row(c)
        val t = text(c, label, 15f)
        r.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = Switch(c)
        sw.isChecked = checked
        sw.thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(ACCENT, MUTED))
        sw.trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(ACCENT_DARK, LINE))
        sw.setOnCheckedChangeListener { _, v -> onChange(v) }
        r.addView(sw)
        r.setPadding(0, dp(c, 6), 0, dp(c, 6))
        return r
    }

    fun divider(c: Context): View {
        val v = View(c)
        v.setBackgroundColor(LINE)
        v.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 1))
        return v
    }

    /** A small white/black square showing the colour a player had. */
    fun colorDot(c: Context, color: Int): View {
        val v = View(c)
        val g = GradientDrawable()
        g.cornerRadius = dp(c, 2).toFloat()
        when (color) {
            1 -> { g.setColor(0xFFF2F2F2.toInt()); g.setStroke(dp(c, 1), 0xFF8A949E.toInt()) }
            2 -> { g.setColor(0xFF000000.toInt()); g.setStroke(dp(c, 1), 0xFF8A949E.toInt()) }
            else -> g.setColor(0)
        }
        v.background = g
        val sz = dp(c, 11)
        v.layoutParams = LinearLayout.LayoutParams(sz, sz)
        return v
    }

    fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
    const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    fun resultColor(res: String): Int {
        val r = res.trim()
        return when {
            r == "1" || r == "+" || r.startsWith("1 ") -> WIN
            r == "0" || r == "-" -> LOSS
            r.contains("½") -> AMBER
            else -> TEXT
        }
    }
}
