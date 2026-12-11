package amirz.shortcut

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.android.launcher3.R
import com.android.launcher3.util.Executors
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.MaterialColors
import amirz.shade.ShadeFont
import amirz.shade.customization.ShadeStyle
import java.text.Collator
import java.util.Locale
import kotlin.math.max

/**
 * "Aktivität auswählen": lists the exported pages (activities) of all apps, grouped by app,
 * and returns a pinned shortcut to the chosen page via [ShortcutManager].
 */
class CreateShortcut : AppCompatActivity() {

    /** One app with its pages. */
    private class Group(val appLabel: String, val appIcon: Drawable) {
        val pages = ArrayList<Page>()
    }

    /** One page (activity) of an app. */
    private class Page(
        val component: ComponentName,
        val label: String,
        val className: String,
        val info: ResolveInfo
    )

    private val mGroups = ArrayList<Group>()

    /** Flat list of the visible rows: Group (header) or Page. */
    private val mRows = ArrayList<Any>()
    private lateinit var mAdapter: Adapter
    private var mQuery = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        ShadeFont.override(this)
        ShadeStyle.override(this)
        DynamicColors.applyToActivityIfAvailable(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.create_shortcut_activity)

        val toolbar = findViewById<Toolbar>(R.id.shortcut_toolbar)
        setSupportActionBar(toolbar)
        supportActionBar!!.setDisplayHomeAsUpEnabled(true)
        toolbar.setNavigationOnClickListener { finish() }
        for (i in 0 until toolbar.childCount) {
            val child = toolbar.getChildAt(i)
            if (child is ImageButton) {
                child.setBackgroundResource(R.drawable.settings_back_background)
            }
        }

        val list = findViewById<RecyclerView>(R.id.shortcut_list)
        val appBar = findViewById<View>(R.id.shortcut_app_bar)
        findViewById<View>(R.id.shortcut_root).setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or
                    WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            view.setPadding(bars.left, 0, bars.right, 0)
            appBar.setPadding(0, bars.top, 0, 0)
            list.setPadding(0, dp(8), 0, bars.bottom + dp(6))
            WindowInsets.CONSUMED
        }

        mAdapter = Adapter()
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = mAdapter

        val search = findViewById<EditText>(R.id.shortcut_search)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}

            override fun afterTextChanged(s: Editable) {
                mQuery = s.toString().trim().lowercase(Locale.getDefault())
                updateRows()
            }
        })

        Executors.UI_HELPER_EXECUTOR.execute {
            val groups = loadGroups()
            runOnUiThread {
                if (isDestroyed) {
                    return@runOnUiThread
                }
                mGroups.clear()
                mGroups.addAll(groups)
                updateRows()
            }
        }
    }

    private fun loadGroups(): List<Group> {
        val pm = packageManager
        val infos = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN),
            PackageManager.ResolveInfoFlags.of(0))
        val byPackage = LinkedHashMap<String, Group>()
        for (ri in infos) {
            val ai = ri.activityInfo
            if (!ai.exported) {
                continue
            }
            val g = byPackage.getOrPut(ai.packageName) {
                Group(ai.applicationInfo.loadLabel(pm).toString(), ai.applicationInfo.loadIcon(pm))
            }
            val className = if (ai.name.startsWith(ai.packageName + ".")) {
                ai.name.substring(ai.packageName.length)
            } else {
                ai.name
            }
            g.pages.add(Page(ComponentName(ai.packageName, ai.name),
                ri.loadLabel(pm).toString(), className, ri))
        }
        val collator = Collator.getInstance()
        val groups = ArrayList(byPackage.values)
        groups.sortWith { a, b -> collator.compare(a.appLabel, b.appLabel) }
        for (g in groups) {
            g.pages.sortWith { a, b ->
                val c = collator.compare(a.label, b.label)
                if (c != 0) c else a.className.compareTo(b.className)
            }
        }
        return groups
    }

    private fun updateRows() {
        mRows.clear()
        for (g in mGroups) {
            val appMatches = matches(g.appLabel)
            val pages = g.pages.filter { appMatches || matches(it.label) || matches(it.className) }
            if (pages.isNotEmpty()) {
                mRows.add(g)
                mRows.addAll(pages)
            }
        }
        mAdapter.notifyDataSetChanged()
    }

    private fun matches(text: String): Boolean =
        mQuery.isEmpty() || text.lowercase(Locale.getDefault()).contains(mQuery)

    private fun onPageChosen(page: Page) {
        val sm = getSystemService(ShortcutManager::class.java)
        val launch = Intent(Intent.ACTION_MAIN)
            .setComponent(page.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val label = if (TextUtils.isEmpty(page.label)) page.className else page.label
        val shortcut = ShortcutInfo.Builder(this, page.component.flattenToShortString())
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(createIcon(sm, page.info.loadIcon(packageManager)))
            .setIntent(launch)
            .build()
        setResult(RESULT_OK, sm.createShortcutResultIntent(shortcut))
        finish()
    }

    private fun dp(value: Int): Int = Math.round(value * resources.displayMetrics.density)

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        override fun getItemViewType(position: Int): Int =
            if (mRows[position] is Group) TYPE_HEADER else TYPE_PAGE

        override fun getItemCount(): Int = mRows.size

        override fun onCreateViewHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder =
            if (type == TYPE_HEADER) HeaderHolder() else PageHolder()

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val row = mRows[position]
            if (holder is HeaderHolder) {
                val g = row as Group
                holder.icon.setImageDrawable(g.appIcon)
                holder.title.text = g.appLabel
                return
            }
            val p = row as Page
            val h = holder as PageHolder
            h.title.text = p.label
            h.summary.text = p.className
            h.itemView.setOnClickListener { onPageChosen(p) }

            // Rounded card per app: big outer corners, small inner corners, 2 dp gaps.
            val first = mRows[position - 1] !is Page
            val last = position + 1 >= mRows.size || mRows[position + 1] !is Page
            val big = dp(24).toFloat()
            val small = dp(4).toFloat()
            val top = if (first) big else small
            val bottom = if (last) big else small
            val bg = GradientDrawable()
            bg.setColor(MaterialColors.getColor(h.itemView,
                com.google.android.material.R.attr.colorSurfaceBright, Color.WHITE))
            bg.cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
            h.card.background = bg
            (h.itemView.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin =
                if (last) 0 else dp(2)
        }
    }

    private inner class HeaderHolder : RecyclerView.ViewHolder(LinearLayout(this@CreateShortcut)) {
        val icon: ImageView
        val title: TextView

        init {
            val row = itemView as LinearLayout
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(30), dp(20), dp(30), dp(8))
            row.layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            icon = ImageView(this@CreateShortcut)
            val ilp = LinearLayout.LayoutParams(dp(24), dp(24))
            ilp.marginEnd = dp(12)
            row.addView(icon, ilp)
            title = TextView(this@CreateShortcut)
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            title.typeface = Typeface.create(Typeface.DEFAULT, 500, false)
            title.setTextColor(MaterialColors.getColor(row,
                androidx.appcompat.R.attr.colorPrimary, Color.DKGRAY))
            row.addView(title)
        }
    }

    private inner class PageHolder : RecyclerView.ViewHolder(LinearLayout(this@CreateShortcut)) {
        val card: LinearLayout = itemView as LinearLayout
        val title: TextView
        val summary: TextView

        init {
            card.orientation = LinearLayout.VERTICAL
            card.setPadding(dp(20), dp(14), dp(20), dp(14))
            val lp = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.leftMargin = dp(16)
            lp.rightMargin = dp(16)
            card.layoutParams = lp
            card.isClickable = true
            card.clipToOutline = true
            card.foreground = getDrawable(resolveAttr(android.R.attr.selectableItemBackground))

            title = TextView(this@CreateShortcut)
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            title.setTextColor(MaterialColors.getColor(card,
                com.google.android.material.R.attr.colorOnSurface, Color.BLACK))
            card.addView(title)
            summary = TextView(this@CreateShortcut)
            summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            summary.setTextColor(MaterialColors.getColor(card,
                com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY))
            card.addView(summary)
        }
    }

    private fun resolveAttr(attr: Int): Int {
        val tv = TypedValue()
        theme.resolveAttribute(attr, tv, true)
        return tv.resourceId
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_PAGE = 1

        /** Shortcut icons must be bitmaps: icons from other apps are drawn into one. */
        fun createIcon(sm: ShortcutManager, d: Drawable): Icon {
            val size = max(sm.iconMaxWidth, sm.iconMaxHeight)
            if (d is AdaptiveIconDrawable) {
                val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val c = Canvas(b)
                for (layer in arrayOf(d.background, d.foreground)) {
                    if (layer != null) {
                        layer.setBounds(0, 0, size, size)
                        layer.draw(c)
                    }
                }
                return Icon.createWithAdaptiveBitmap(b)
            }
            val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, size, size)
            d.draw(Canvas(b))
            return Icon.createWithBitmap(b)
        }
    }
}
