package com.example.coatracking.ui.delivery

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.coatracking.R
import com.example.coatracking.data.remote.dto.WorkOrderDto
import com.google.android.material.card.MaterialCardView

class WorkOrderAdapter(
    private val onClick: (WorkOrderDto) -> Unit
) : ListAdapter<WorkOrderDto, WorkOrderAdapter.VH>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_work_order, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(getItem(position))
    }

    inner class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val card: MaterialCardView = itemView.findViewById(R.id.cardWo)
        private val txtSpkNo: TextView = itemView.findViewById(R.id.txtSpkNo)
        private val txtStatus: TextView = itemView.findViewById(R.id.txtWoStatus)
        private val txtType: TextView = itemView.findViewById(R.id.txtWoType)
        private val txtRoute: TextView = itemView.findViewById(R.id.txtWoRoute)
        private val txtExpire: TextView = itemView.findViewById(R.id.txtWoExpire)

        fun bind(item: WorkOrderDto) {
            txtSpkNo.text = item.code
            txtStatus.text = item.status.uppercase()
            txtType.text = friendlyType(item.delivery?.type)
            txtRoute.text = item.routeSummary
                ?: itemView.context.getString(
                    R.string.wo_route_format,
                    item.delivery?.pickup?.label ?: "-",
                    item.delivery?.drop?.label ?: "-"
                )
            txtExpire.text = item.expiresAt?.let {
                itemView.context.getString(R.string.wo_expires_format, it)
            }.orEmpty()
            card.setOnClickListener { onClick(item) }
        }

        private fun friendlyType(raw: String?): String = when (raw) {
            "single_drop" -> "Single Drop"
            "multi_drop" -> "Multi Drop"
            "shuttle" -> "Shuttle"
            null -> "-"
            else -> raw
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<WorkOrderDto>() {
            override fun areItemsTheSame(oldItem: WorkOrderDto, newItem: WorkOrderDto) =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: WorkOrderDto, newItem: WorkOrderDto) =
                oldItem == newItem
        }
    }
}
