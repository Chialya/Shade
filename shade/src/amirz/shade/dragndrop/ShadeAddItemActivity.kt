package amirz.shade.dragndrop

import android.os.Bundle
import com.android.launcher3.dragndrop.AddItemActivity
import amirz.shade.ShadeFont
import amirz.shade.customization.ShadeStyle

class ShadeAddItemActivity : AddItemActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        ShadeFont.override(this)
        ShadeStyle.override(this)
        super.onCreate(savedInstanceState)
    }
}
