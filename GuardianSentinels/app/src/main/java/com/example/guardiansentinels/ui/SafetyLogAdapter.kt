package com.example.guardiansentinels.ui

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.guardiansentinels.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SafetyLogAdapter(private val logs: List<SafetyLog>) :
    RecyclerView.Adapter<SafetyLogAdapter.LogViewHolder>() {

    class LogViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTime: TextView = view.findViewById(android.R.id.text1)
        val tvContent: TextView = view.findViewById(android.R.id.text2)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LogViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(android.R.layout.simple_list_item_2, parent, false)
        return LogViewHolder(view)
    }

    override fun onBindViewHolder(holder: LogViewHolder, position: Int) {
        val log = logs[position]
        val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        
        holder.tvTime.text = timeFormat.format(Date(log.timestamp))
        holder.tvContent.text = log.reason

        if (log.isHarmful) {
            holder.tvContent.setTextColor(Color.RED)
        } else {
            holder.tvContent.setTextColor(Color.GREEN)
        }
    }

    override fun getItemCount() = logs.size
}
