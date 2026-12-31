package com.catime.ime

import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.catime.pinyin.Candidate

class CandidateAdapter(
    private val onCandidateClick: (Candidate) -> Unit
) : RecyclerView.Adapter<CandidateAdapter.VH>() {

    private var items: List<Candidate> = emptyList()
    private var colors: CatKeyboardColors = CatKeyboardThemes.LIGHT

    fun submitList(newItems: List<Candidate>) {
        items = newItems
        notifyDataSetChanged()
    }

    fun setTheme(newColors: CatKeyboardColors) {
        colors = newColors
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val density = parent.resources.displayMetrics.density
        val tv = TextView(parent.context).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding((9 * density).toInt(), (1.5f * density).toInt(), (9 * density).toInt(), (1.5f * density).toInt())
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = (6 * density).toInt()
                topMargin = (2 * density).toInt()
                bottomMargin = (2 * density).toInt()
            }
        }
        return VH(tv)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        val tv = holder.textView
        val density = tv.resources.displayMetrics.density
        tv.text = item.text
        if (position == 0) {
            val c = colors
            tv.setTextColor(c.firstCandidateText)
            tv.background = GradientDrawable().apply {
                setColor(c.firstCandidateBg)
                cornerRadius = 7f * density
            }
        } else {
            tv.setTextColor(colors.candidateText)
            tv.background = null
        }
        tv.setOnClickListener { onCandidateClick(item) }
    }

    class VH(val textView: TextView) : RecyclerView.ViewHolder(textView)
}
