package kr.s25.hanmadi

import android.app.Activity
import android.app.Dialog
import android.content.ComponentName
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import java.util.concurrent.Executors

object AppPicker {
    fun show(host: Activity, catalog: AppCatalog, ambiguous: Boolean = false, control: Boolean = false,
             select: (LauncherApp) -> Unit) {
        with(Panel(host)) {
            val search = entry("앱 이름으로 찾기", Planner.MAX_INPUT).apply {
                setCompoundDrawablesRelative(host.symbol(R.drawable.ic_sanz_search,"#516683",20),null,null,null)
                compoundDrawablePadding = dp(10)
                background = bg("#F4F7FC",15).apply { setStroke(dp(1),0xFFD9E4EF.toInt()) }
                setHintTextColor(0xFF546A84.toInt())
            }
            val empty = text("일치하는 앱이 없어요.")
            val list = ListView(host).apply {
                isSaveEnabled = false
                divider = ColorDrawable(0x1C456DC9)
                dividerHeight = dp(1)
            }
            val loader = Executors.newSingleThreadExecutor()
            val icons = android.util.LruCache<ComponentName,android.graphics.drawable.Drawable.ConstantState>(40)
            val content = stack().apply {
                val heading = when {
                    ambiguous -> "이름이 같은 앱을 골라 주세요"
                    control -> "조작할 앱 선택"
                    else -> "설치된 앱"
                }
                put(row().apply {
                    put(text(heading,21,Palette.ink,true).apply { isAccessibilityHeading=true },weight=1f)
                })
                if (!ambiguous) put(search,14)
                put(empty, 12)
                addView(list,LinearLayout.LayoutParams(-1,0,1f).apply { topMargin=dp(8) })
            }
            class Item {
                val icon = ImageView(host)
                val title = text("",16,"#101F3D",true)
                val detail = text("",12,"#5C6F87")
                val row = LinearLayout(host).apply {
                    setPadding(dp(3),dp(11),dp(3),dp(11))
                    gravity = Gravity.CENTER_VERTICAL
                    addView(icon,LinearLayout.LayoutParams(dp(46),dp(46)))
                    put(stack().apply { put(title); put(detail,1) },weight=1f,gap=13)
                    put(ImageView(host).apply {
                        setImageDrawable(host.symbol(R.drawable.ic_sanz_next,"#7A8CA4",16))
                    },gap=5,wrap=true)
                }
                fun bind(app: LauncherApp, duplicate:Boolean) {
                    title.text = app.title
                    detail.text = if (duplicate) app.activity else app.pkg
                    val key = ComponentName(app.pkg,app.activity)
                    icon.tag = key
                    val cached = icons.get(key)
                    icon.setImageDrawable(cached?.newDrawable(host.resources) ?: host.symbol(R.drawable.ic_sanz_apps,"#68839C",24))
                    if (cached == null && !loader.isShutdown) loader.execute {
                        val loaded = runCatching { host.packageManager.getActivityIcon(key) }.getOrNull() ?: return@execute
                        loaded.constantState?.let { icons.put(key,it) }
                        host.runOnUiThread {
                            if (!loader.isShutdown && icon.tag == key) icon.setImageDrawable(loaded)
                        }
                    }
                }
            }
            val adapter = object : BaseAdapter() {
                var shown = catalog.entries
                val duplicates = shown.groupingBy { it.title to it.pkg }.eachCount()
                override fun getCount() = shown.size
                override fun getItem(position: Int) = shown[position]
                override fun getItemId(position: Int) = position.toLong()
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val item = convertView?.tag as? Item ?: Item().also { it.row.tag = it }
                    val app = getItem(position)
                    item.bind(app,duplicates.getValue(app.title to app.pkg) > 1)
                    return item.row
                }
            }
            list.adapter = adapter
            list.emptyView = empty
            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    adapter.shown = catalog.search(s.toString())
                    adapter.notifyDataSetChanged()
                    list.setSelection(0)
                }
                override fun afterTextChanged(s: Editable?) {}
            })
            val dialog = Dialog(host,R.style.AppTheme)
            content.background=SanzSurface(host,SanzSurface.Kind.CHAT)
            content.put(button("취소",white) { dialog.dismiss() },8)
            content.setPadding(dp(20),dp(20),dp(20),dp(14))
            dialog.setContentView(content)
            dialog.setCanceledOnTouchOutside(true)
            dialog.window?.apply {
                setGravity(Gravity.BOTTOM)
                setDimAmount(.5f)
                addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
                val h=host.windowManager.currentWindowMetrics.bounds.height()
                setLayout(-1,(h*.86f).toInt())
            }
            dialog.setOnDismissListener { loader.shutdownNow() }
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            list.setOnItemClickListener { _, _, position, _ ->
                val app = adapter.getItem(position)
                dialog.dismiss()
                select(app)
            }
            dialog.show()

        }
    }
}
