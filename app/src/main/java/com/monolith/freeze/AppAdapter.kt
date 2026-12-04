package com.monolith.freeze

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton

class AppAdapter(
    private val onToggleFreeze: (AppItem) -> Unit,
    private val onToggleBookmark: (AppItem) -> Unit,
    private val onRowClick: (AppItem) -> Unit
) : RecyclerView.Adapter<AppAdapter.ViewHolder>() {

    private var items: List<AppItem> = emptyList()

    private val grayscaleFilter: ColorMatrixColorFilter by lazy {
        val cm = ColorMatrix()
        cm.setSaturation(0f)
        ColorMatrixColorFilter(cm)
    }

    fun submitList(newItems: List<AppItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_app, parent, false)
        return ViewHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        val ctx = holder.itemView.context

        holder.tvName.text = item.label
        holder.tvPackage.text = item.packageName
        holder.ivIcon.setImageDrawable(item.icon)

        if (item.isFrozen) {
            holder.ivIcon.colorFilter = grayscaleFilter
            holder.ivIcon.alpha = 0.55f
            holder.tvBadge.visibility = View.VISIBLE
            holder.tvBadge.text = "FROZEN"
            holder.tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.ice_cyan))
            holder.tvBadge.setBackgroundResource(R.drawable.bg_badge_frozen)
            holder.btnAction.text = "Unfreeze"
            holder.btnAction.setBackgroundColor(ContextCompat.getColor(ctx, R.color.ice_cyan_dim))
            holder.btnAction.setTextColor(ContextCompat.getColor(ctx, R.color.ice_cyan))
        } else {
            holder.ivIcon.colorFilter = null
            holder.ivIcon.alpha = 1.0f
            if (item.isProtected) {
                holder.tvBadge.visibility = View.VISIBLE
                holder.tvBadge.text = "CORE"
                holder.tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.amber))
                holder.tvBadge.setBackgroundResource(R.drawable.bg_badge_warn)
            } else if (item.isSystem) {
                holder.tvBadge.visibility = View.VISIBLE
                holder.tvBadge.text = "SYSTEM"
                holder.tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.text_muted))
                holder.tvBadge.setBackgroundResource(R.drawable.bg_badge_neutral)
            } else {
                holder.tvBadge.visibility = View.GONE
            }
            holder.btnAction.text = "Freeze"
            holder.btnAction.setBackgroundColor(ContextCompat.getColor(ctx, R.color.surface_btn))
            holder.btnAction.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
        }

        holder.btnAction.isEnabled = !item.isProtected
        holder.btnAction.alpha = if (item.isProtected) 0.35f else 1.0f

        holder.btnBookmark.setImageResource(
            if (item.isInFreezeList) R.drawable.ic_pin_filled else R.drawable.ic_pin_outline
        )
        holder.btnBookmark.setColorFilter(
            ContextCompat.getColor(
                ctx,
                if (item.isInFreezeList) R.color.ice_cyan else R.color.text_muted
            )
        )

        holder.btnAction.setOnClickListener { onToggleFreeze(item) }
        holder.btnBookmark.setOnClickListener { onToggleBookmark(item) }
        holder.itemView.setOnClickListener { onRowClick(item) }
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivIcon: ImageView = view.findViewById(R.id.ivIcon)
        val tvName: TextView = view.findViewById(R.id.tvName)
        val tvPackage: TextView = view.findViewById(R.id.tvPackage)
        val tvBadge: TextView = view.findViewById(R.id.tvBadge)
        val btnBookmark: ImageButton = view.findViewById(R.id.btnBookmark)
        val btnAction: MaterialButton = view.findViewById(R.id.btnAction)
    }
}
