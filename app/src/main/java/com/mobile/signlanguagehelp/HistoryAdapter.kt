package com.mobile.signlanguagehelp

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

data class HistoryItem(val text: String, val type: String)

class HistoryAdapter(private val historyList: MutableList<HistoryItem>) :
    RecyclerView.Adapter<HistoryAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvType: TextView = view.findViewById(R.id.tvHistoryType)
        val tvText: TextView = view.findViewById(R.id.tvHistoryText)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_history, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = historyList[position]
        holder.tvText.text = item.text
        holder.tvType.text = item.type
        
        if (item.type == "VOICE") {
            holder.tvType.setTextColor(android.graphics.Color.parseColor("#38BDF8"))
        } else {
            holder.tvType.setTextColor(android.graphics.Color.parseColor("#34D399"))
        }
    }

    override fun getItemCount() = historyList.size

    fun addItem(item: HistoryItem) {
        historyList.add(0, item) // Thêm lên đầu danh sách
        notifyItemInserted(0)
    }
}
