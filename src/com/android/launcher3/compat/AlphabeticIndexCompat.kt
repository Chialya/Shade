package com.android.launcher3.compat

import android.content.Context
import android.icu.text.AlphabeticIndex
import android.os.LocaleList
import com.android.launcher3.Utilities
import java.util.Locale

open class AlphabeticIndexCompat(locales: LocaleList) {

    private val mDefaultMiscLabel: String
    private val mBaseIndex: AlphabeticIndex.ImmutableIndex<*>

    constructor(context: Context) : this(context.resources.configuration.locales)

    init {
        val localeCount = locales.size()

        val primaryLocale = if (localeCount == 0) Locale.ENGLISH else locales.get(0)
        val indexBuilder = AlphabeticIndex<Any>(primaryLocale)
        for (i in 1 until localeCount) {
            indexBuilder.addLabels(locales.get(i))
        }
        indexBuilder.addLabels(Locale.ENGLISH)
        mBaseIndex = indexBuilder.buildImmutableIndex()

        mDefaultMiscLabel = if (primaryLocale.language == Locale.JAPANESE.language) {
            // Japanese character 他 ("misc")
            "他"
            // TODO(winsonc, omakoto): We need to handle Japanese sections better,
            // especially the kanji
        } else {
            // Dot
            MID_DOT
        }
    }

    /**
     * Computes the section name for an given string `cs`.
     */
    fun computeSectionName(cs: CharSequence?): String {
        val s = Utilities.trim(cs)!!
        val sectionName = mBaseIndex.getBucket(mBaseIndex.getBucketIndex(s)).label
        if (Utilities.trim(sectionName)!!.isEmpty() && s.length > 0) {
            val c = s.codePointAt(0)
            val startsWithDigit = Character.isDigit(c)
            if (startsWithDigit) {
                // Digit section
                return "#"
            } else {
                val startsWithLetter = Character.isLetter(c)
                return if (startsWithLetter) {
                    mDefaultMiscLabel
                } else {
                    // In languages where these differ, this ensures that we differentiate
                    // between the misc section in the native language and a misc section
                    // for everything else.
                    MID_DOT
                }
            }
        }
        return sectionName
    }

    companion object {
        private const val MID_DOT = "∙"
    }
}
