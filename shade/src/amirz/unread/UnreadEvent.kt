package amirz.unread

import android.view.View

class UnreadEvent internal constructor() {
    val text: MutableList<String> = ArrayList()
    var onClickListener: View.OnClickListener? = null
    var onLongClickListener: View.OnLongClickListener? = null
}
