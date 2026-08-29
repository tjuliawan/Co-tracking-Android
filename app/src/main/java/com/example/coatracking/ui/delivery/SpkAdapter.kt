package com.example.coatracking.ui.delivery

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.coatracking.R
import com.example.coatracking.data.remote.dto.SpkDto
import com.google.android.material.card.MaterialCardView

/**
 * Adapter list SPK (drv_tr_spk) — reuse `item_work_order.xml`.
 */
class SpkAdapter(
    private val onClick: (SpkDto) -> Unit
) : ListAdapter<SpkDto, SpkAdapter.VH>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_work_order, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(getItem(position))

    inner class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val card: MaterialCardView = itemView.findViewById(R.id.cardWo)
        private val txtSpkNo: TextView = itemView.findViewById(R.id.txtSpkNo)
        private val txtStatus: TextView = itemView.findViewById(R.id.txtWoStatus)
        private val txtType: TextView = itemView.findViewById(R.id.txtWoType)
        private val txtRoute: TextView = itemView.findViewById(R.id.txtWoRoute)
        private val txtExpire: TextView = itemView.findViewById(R.id.txtWoExpire)

        fun bind(item: SpkDto) {
            txtSpkNo.text = item.drvSpkCode
            txtStatus.text = if (item.drvStatus == "closed" && item.drvCloseType == "request") {
                "SELESAI (CATATAN)"
            } else {
                item.drvStatus.uppercase()
            }
            txtType.text = item.dest?.drvCodedesc ?: "-"
            val from = item.from?.drvDestDesc ?: item.from?.drvDestCode ?: "-"
            val dest = item.dest?.drvDestDesc ?: item.dest?.drvDestCode ?: "-"
            txtRoute.text = "$from → $dest"
            txtExpire.text = item.drvSpkDate?.let { it.substring(0, minOf(16, it.length)).replace("T", " ") }.orEmpty()
            card.setOnClickListener { onClick(item) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<SpkDto>() {
            override fun areItemsTheSame(oldItem: SpkDto, newItem: SpkDto) = oldItem.id == newItem.id
            override fun areContentsTheSame(oldItem: SpkDto, newItem: SpkDto) = oldItem == newItem
        }
    }
}
