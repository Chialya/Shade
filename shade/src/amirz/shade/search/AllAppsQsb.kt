package amirz.shade.search

import android.content.Context
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.text.Selection
import android.text.SpannableStringBuilder
import android.text.method.TextKeyListener
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.View
import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.getSize
import android.view.View.MeasureSpec.makeMeasureSpec
import android.view.animation.Interpolator
import androidx.core.graphics.ColorUtils
import com.android.launcher3.DeviceProfile
import com.android.launcher3.Insettable
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState.Companion.ALL_APPS_CONTENT
import com.android.launcher3.R
import com.android.launcher3.Utilities.prefixTextWithIcon
import com.android.launcher3.allapps.AllAppsContainerView
import com.android.launcher3.allapps.AllAppsStore
import com.android.launcher3.allapps.AlphabeticalAppsList
import com.android.launcher3.allapps.SearchUiManager
import com.android.launcher3.allapps.search.AllAppsSearchBarController
import com.android.launcher3.anim.PropertySetter
import com.android.launcher3.icons.IconNormalizer.Companion.ICON_VISIBLE_AREA_FACTOR
import com.android.launcher3.qsb.QsbContainerView
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.Themes
import amirz.shade.hidden.HiddenAppsSearchAlgorithm
import kotlin.math.max
import kotlin.math.roundToInt

class AllAppsQsb @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : QsbContainerView(context, attrs, defStyleAttr), Insettable, SearchUiManager,
    AllAppsSearchBarController.Callbacks, AllAppsStore.OnUpdateListener {

    private val mLauncher: Launcher = Launcher.getLauncher(context)
    private val mSearchBarController = AllAppsSearchBarController()
    private val mSearchQueryBuilder = SpannableStringBuilder()
    private var mApps: AlphabeticalAppsList? = null
    private var mAppsView: AllAppsContainerView? = null

    // This value was used to position the QSB. We store it here for translationY animations.
    private val mFixedTranslationY: Float
    private val mMarginTopAdjusting: Float
    private val mMinTopInset: Int

    // Delegate views.
    private lateinit var mFallbackSearchView: AllAppsSearchBackground
    private lateinit var mFallbackSearchViewText: EditText
    private var mSearchRequested = false

    init {
        Selection.setSelection(mSearchQueryBuilder, 0)

        mFixedTranslationY = translationY
        mMarginTopAdjusting = mFixedTranslationY - paddingTop
        setPadding(0, 0, 0, 0)

        mMinTopInset = context.resources.getDimensionPixelSize(R.dimen.all_apps_min_top_inset)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mLauncher.appsView.appsStore.addUpdateListener(this)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mLauncher.appsView.appsStore.removeUpdateListener(this)
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        mFallbackSearchView = findViewById(R.id.fallback_search_view)
        mFallbackSearchViewText = findViewById(R.id.fallback_search_view_text)
        mFallbackSearchView.visibility = View.INVISIBLE

        val context = context
        var bgColor = Themes.getAttrColor(context, R.attr.shadeColorSearchBar)
        var overlay = Themes.getAttrColor(context, R.attr.shadeColorAllAppsOverlay)
        if (ColorUtils.setAlphaComponent(overlay, 0) != overlay) {
            // Alpha is not zero, so update it to the right value.
            overlay = ColorUtils.setAlphaComponent(overlay,
                context.resources.getInteger(R.integer.shade_qsb_color_alpha))
            bgColor = ColorUtils.compositeColors(overlay, bgColor)
        }
        mFallbackSearchView.setColor(bgColor)

        // The corners should be 2x as curved as the dialog curve.
        val radius = Themes.getDialogCornerRadius(context) * 2f
        mFallbackSearchView.setRadius(radius)

        val inset = mFallbackSearchView.background as InsetDrawable
        val ripple = inset.drawable as RippleDrawable
        val shape = ripple.findDrawableByLayerId(android.R.id.mask) as GradientDrawable
        shape.cornerRadius = radius

        mFallbackSearchViewText.setSpannedHint(
            prefixTextWithIcon(context, R.drawable.ic_allapps_search,
                mFallbackSearchViewText.hint))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)

        // Update the width to match the grid padding
        val myRequestedWidth = getSize(widthMeasureSpec)
        val myRequestedHeight = getSize(heightMeasureSpec)

        val dp = mLauncher.deviceProfile
        val appsView = mAppsView!!
        val rowWidth = myRequestedWidth - appsView.activeRecyclerView!!.paddingLeft -
                appsView.activeRecyclerView!!.paddingRight

        val cellWidth = DeviceProfile.calculateCellWidth(rowWidth, dp.inv.numHotseatIcons)
        val iconVisibleSize = (ICON_VISIBLE_AREA_FACTOR * dp.iconSizePx).roundToInt()
        val iconPadding = cellWidth - iconVisibleSize

        val myWidth = rowWidth - iconPadding + paddingLeft + paddingRight

        val widgetPad = resources.getDimensionPixelSize(R.dimen.qsb_widget_padding)
        mFallbackSearchView.measure(makeMeasureSpec(myWidth + 2 * widgetPad, EXACTLY),
            makeMeasureSpec(myRequestedHeight + widgetPad, EXACTLY))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)

        // Shift the widget horizontally so that its centered in the parent (b/63428078)
        val parent = parent as View
        val availableWidth = parent.width - parent.paddingLeft - parent.paddingRight
        val myWidth = right - left
        val expectedLeft = parent.paddingLeft + (availableWidth - myWidth) / 2
        val shift = expectedLeft - left
        translationX = shift.toFloat()
    }

    override fun initialize(appsView: AllAppsContainerView) {
        mApps = appsView.apps
        mAppsView = appsView
        mSearchBarController.initialize(
            HiddenAppsSearchAlgorithm(mLauncher, appsView.appsStore),
            mFallbackSearchViewText, mLauncher, this)
    }

    override fun onAppsUpdated() {
        mSearchBarController.refreshSearchResult()
    }

    override fun resetSearch() {
        mSearchBarController.reset()
    }

    override fun preDispatchKeyEvent(event: KeyEvent) {
        // Determine if the key event was actual text, if so, focus the search bar and then dispatch
        // the key normally so that it can process this key event
        if (!mSearchBarController.isSearchFieldFocused &&
                event.action == KeyEvent.ACTION_DOWN) {
            val unicodeChar = event.unicodeChar
            val isKeyNotWhitespace = unicodeChar > 0 &&
                    !Character.isWhitespace(unicodeChar) && !Character.isSpaceChar(unicodeChar)
            if (isKeyNotWhitespace) {
                val gotKey = TextKeyListener.getInstance().onKeyDown(this, mSearchQueryBuilder,
                    event.keyCode, event)
                if (gotKey && mSearchQueryBuilder.isNotEmpty()) {
                    mSearchBarController.focusSearchField()
                }
            }
        }
    }

    override fun onSearchResult(query: String?, apps: ArrayList<ComponentKey>?) {
        if (apps != null) {
            mApps!!.setOrderedFilter(apps)
            notifyResultChanged()
            mAppsView!!.setLastSearchQuery(query)
        }
    }

    override fun clearSearchResult() {
        if (mApps!!.setOrderedFilter(null)) {
            notifyResultChanged()
        }

        // Clear the search query
        mSearchQueryBuilder.clear()
        mSearchQueryBuilder.clearSpans()
        Selection.setSelection(mSearchQueryBuilder, 0)
        mAppsView!!.onClearSearchResult()
    }

    private fun notifyResultChanged() {
        val appsView = mAppsView!!
        appsView.onSearchResultsChanged()
        appsView.floatingHeaderView.setCollapsed(mApps!!.hasNoFilteredResults())
    }

    override fun setInsets(insets: Rect) {
        val mlp = layoutParams as MarginLayoutParams
        val topInset = max(mMinTopInset, insets.top)
        mlp.topMargin = max(-mFixedTranslationY, topInset - mMarginTopAdjusting).roundToInt()
        requestLayout()
    }

    override fun getScrollRangeDelta(insets: Rect?): Float = 0f

    override fun setContentVisibility(
        visibleElements: Int,
        setter: PropertySetter,
        interpolator: Interpolator?
    ) {
        val showAllApps = (visibleElements and ALL_APPS_CONTENT) != 0
        setter.setViewAlpha(mFallbackSearchView, if (showAllApps) 1f else 0f, interpolator)
    }

    fun requestSearch() {
        mSearchRequested = true
    }

    fun showKeyboardOnSearchRequest() {
        if (mSearchRequested) {
            mSearchRequested = false
            mFallbackSearchViewText.showKeyboard()
        }
    }

    fun tryClearSearch(): Boolean {
        if (mFallbackSearchViewText.length() > 0) {
            val appsView = mAppsView!!
            appsView.reset(true)
            appsView.requestFocus()
            return true
        }
        return false
    }
}
