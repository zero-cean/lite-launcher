package com.litelauncher.ui

import android.app.Dialog
import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.GradientDrawable
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.litelauncher.R
import com.litelauncher.data.IconCache
import com.litelauncher.model.AppEntry
import com.litelauncher.model.HomeRow

class AppDrawerDialog(
    context: Context,
    private val apps: List<AppEntry>,
    private val iconCache: IconCache,
    private val showButtonHints: Boolean = true,
    private val assignToRowTarget: HomeRow? = null,
    private val lockedPackages: Set<String> = emptySet(),
    private val multiSelectConfig: MultiSelectConfig? = null,
    private val onAppPrimaryAction: (AppEntry) -> Unit = {},
    private val onAppOptionsRequested: (AppEntry) -> Unit = {}
) : Dialog(context, R.style.Theme_LiteLauncher_Dialog) {

    data class MultiSelectConfig(
        val titlePrefix: String,
        val maxTotal: Int,
        val existingFolderCount: Int,
        val onConfirm: (List<String>) -> Unit,
        val onCancel: () -> Unit = {}
    )

    private val titleView: TextView
    private val btnConfirm: TextView
    private val recycler: RecyclerView
    private val adapter: DrawerAdapter
    private val selectedPackages = mutableListOf<String>()
    private var completed = false

    private val grayscaleFilter = ColorMatrixColorFilter(
        ColorMatrix().apply { setSaturation(0f) }
    )

    init {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_app_drawer, null)
        setContentView(view)
        setCanceledOnTouchOutside(multiSelectConfig == null)

        val dm = context.resources.displayMetrics
        window?.setLayout((dm.widthPixels * 0.92f).toInt(), (dm.heightPixels * 0.88f).toInt())

        titleView = view.findViewById(R.id.txtDrawerTitle)
        btnConfirm = view.findViewById(R.id.btnConfirmDrawer)
        val btnClose = view.findViewById<TextView>(R.id.btnCloseDrawer)

        if (multiSelectConfig != null) {
            btnConfirm.visibility = View.VISIBLE
            btnConfirm.setOnClickListener { confirmMultiSelect() }
            btnClose.text = "Cancel"
            btnClose.setOnClickListener { handleMultiSelectBack() }
            updateMultiSelectHeader()
        } else {
            titleView.text = if (assignToRowTarget != null) {
                "Add App to ${assignToRowTarget.title}"
            } else {
                context.getString(R.string.app_drawer_title)
            }
            btnClose.setOnClickListener { dismiss() }
        }

        val hintBar = view.findViewById<ButtonHintBar>(R.id.drawerHintBar)
        if (showButtonHints) {
            hintBar.visibility = View.VISIBLE
            if (multiSelectConfig != null) {
                hintBar.setHints(listOf("A" to "Toggle", "X" to "Done", "B" to "Cancel"))
            } else {
                val primaryLabel = if (assignToRowTarget != null) "Add" else "Launch"
                hintBar.setHints(listOf("A" to primaryLabel, "X" to "Options", "B" to "Back"))
            }
        } else {
            hintBar.visibility = View.GONE
        }

        recycler = view.findViewById(R.id.drawerRecycler)
        recycler.layoutManager = GridLayoutManager(context, HomeRow.MAX_APPS_PER_ROW)
        recycler.itemAnimator = null
        adapter = DrawerAdapter()
        recycler.adapter = adapter

        setOnCancelListener {
            if (!completed) {
                multiSelectConfig?.onCancel?.invoke()
            }
        }

        setOnShowListener {
            val initialPos = if (lockedPackages.isNotEmpty()) {
                apps.indexOfFirst { it.packageName !in lockedPackages }.takeIf { it >= 0 } ?: 0
            } else {
                0
            }
            recycler.scrollToPosition(initialPos)
            recycler.post {
                recycler.findViewHolderForAdapterPosition(initialPos)?.itemView?.requestFocus()
                    ?: recycler.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
                    ?: btnClose.requestFocus()
            }
        }
    }

    private fun updateMultiSelectHeader() {
        val cfg = multiSelectConfig ?: return
        val total = cfg.existingFolderCount + selectedPackages.size
        titleView.text = "${cfg.titlePrefix} ($total/${cfg.maxTotal})"
        btnConfirm.text = if (selectedPackages.isEmpty()) "Done" else "Add (${selectedPackages.size})"
    }

    private fun confirmMultiSelect() {
        val cfg = multiSelectConfig ?: return
        completed = true
        dismiss()
        cfg.onConfirm(selectedPackages.toList())
    }

    private fun cancelAndDismiss() {
        completed = true
        dismiss()
        multiSelectConfig?.onCancel?.invoke()
    }

    private fun handleMultiSelectBack() {
        if (selectedPackages.isEmpty()) {
            cancelAndDismiss()
            return
        }
        val count = selectedPackages.size
        val noun = if (count == 1) "App" else "Apps"
        val options = listOf(
            AppOptionsDialog.OptionItem("Add $count $noun") {
                confirmMultiSelect()
            },
            AppOptionsDialog.OptionItem("Discard Selection", isDestructive = true) {
                cancelAndDismiss()
            },
            AppOptionsDialog.OptionItem("Keep Selecting") {
                // Stay in multi-select picker
            }
        )
        AppOptionsDialog(context, "Unsaved Selection", options).show()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> {
                    if (multiSelectConfig != null) handleMultiSelectBack() else dismiss()
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_A -> {
                    currentFocus?.performClick()
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_START -> {
                    if (multiSelectConfig != null) {
                        confirmMultiSelect()
                    } else {
                        currentFocus?.performLongClick()
                    }
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private inner class DrawerAdapter : RecyclerView.Adapter<DrawerAdapter.VH>() {

        private val iconPx = (56 * context.resources.displayMetrics.density).toInt()
        private val numberBadgeBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(context.getColor(R.color.accent_teal))
        }

        inner class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val icon: ImageView = itemView.findViewById(R.id.drawerItemIcon)
            val label: TextView = itemView.findViewById(R.id.drawerItemLabel)
            val badge: TextView = itemView.findViewById(R.id.txtDrawerCheckBadge)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_drawer_app, parent, false)
            return VH(v)
        }

        override fun getItemCount(): Int = apps.size

        override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
            if (payloads.contains(PAYLOAD_BADGE)) {
                bindSelectionBadge(holder, apps[position])
                return
            }
            super.onBindViewHolder(holder, position, payloads)
        }

        private fun bindSelectionBadge(holder: VH, app: AppEntry) {
            val cfg = multiSelectConfig ?: return
            val selectedIdx = selectedPackages.indexOf(app.packageName)
            if (selectedIdx >= 0) {
                val slotNumber = cfg.existingFolderCount + selectedIdx + 1
                holder.badge.visibility = View.VISIBLE
                holder.badge.background = numberBadgeBg
                holder.badge.text = slotNumber.toString()
            } else {
                holder.badge.visibility = View.GONE
            }
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val app = apps[position]
            holder.label.text = app.label
            holder.icon.tag = app.packageName

            val cached = iconCache.getCached(app.packageName, iconPx)
            if (cached != null) {
                holder.icon.setImageBitmap(cached.bitmap)
            } else {
                holder.icon.setImageDrawable(null)
                iconCache.loadAsync(app.packageName, iconPx) { loaded ->
                    if (holder.icon.tag == app.packageName) {
                        holder.icon.setImageBitmap(loaded.bitmap)
                    }
                }
            }

            val isLocked = app.packageName in lockedPackages
            if (isLocked) {
                holder.icon.colorFilter = grayscaleFilter
                holder.icon.alpha = 0.35f
                holder.label.alpha = 0.40f
                holder.badge.visibility = View.GONE
                holder.itemView.setOnClickListener { /* locked: no-op */ }
                holder.itemView.setOnLongClickListener(null)
                return
            }

            holder.icon.colorFilter = null
            holder.icon.alpha = 1.0f
            holder.label.alpha = 1.0f

            val cfg = multiSelectConfig
            if (cfg != null) {
                bindSelectionBadge(holder, app)

                holder.itemView.setOnClickListener {
                    val adapterPos = holder.adapterPosition
                    if (adapterPos == RecyclerView.NO_POSITION) return@setOnClickListener
                    val existingIdx = selectedPackages.indexOf(app.packageName)
                    if (existingIdx >= 0) {
                        val packagesToRefresh = selectedPackages.subList(existingIdx, selectedPackages.size).toSet()
                        selectedPackages.removeAt(existingIdx)
                        updateMultiSelectHeader()
                        apps.forEachIndexed { idx, entry ->
                            if (entry.packageName in packagesToRefresh) {
                                notifyItemChanged(idx, PAYLOAD_BADGE)
                            }
                        }
                    } else {
                        val total = cfg.existingFolderCount + selectedPackages.size
                        if (total >= cfg.maxTotal) {
                            Toast.makeText(
                                context,
                                "Folder is full (${cfg.maxTotal}/${cfg.maxTotal})",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            selectedPackages.add(app.packageName)
                            updateMultiSelectHeader()
                            notifyItemChanged(adapterPos, PAYLOAD_BADGE)
                        }
                    }
                }
                holder.itemView.setOnLongClickListener(null)
            } else {
                holder.badge.visibility = View.GONE
                holder.itemView.setOnClickListener {
                    dismiss()
                    onAppPrimaryAction(app)
                }
                holder.itemView.setOnLongClickListener {
                    onAppOptionsRequested(app)
                    true
                }
            }
        }
    }

    companion object {
        private const val PAYLOAD_BADGE = "badge"
    }
}
