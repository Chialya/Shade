/*
 * Copyright (C) 2015 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.launcher3.allapps.search

import android.os.Handler
import android.os.Looper
import com.android.launcher3.AppInfo
import com.android.launcher3.util.ComponentKey
import java.text.Collator

/**
 * The default search implementation.
 */
open class DefaultAppSearchAlgorithm(private val mApps: List<AppInfo>) : SearchAlgorithm {

    @JvmField
    protected val mResultHandler: Handler = Handler(Looper.getMainLooper())

    override fun cancel(interruptActiveRequests: Boolean) {
        if (interruptActiveRequests) {
            mResultHandler.removeCallbacksAndMessages(null)
        }
    }

    override fun doSearch(query: String, callback: AllAppsSearchBarController.Callbacks) {
        val result = getTitleMatchResult(query)
        mResultHandler.post { callback.onSearchResult(query, result) }
    }

    private fun getTitleMatchResult(query: String): ArrayList<ComponentKey> {
        // Do an intersection of the words in the query and each title, and filter out all the
        // apps that don't match all of the words in the query.
        val queryTextLower = query.lowercase()
        val result = ArrayList<ComponentKey>()
        val matcher = StringMatcher.getInstance()
        for (info in mApps) {
            if (matches(info, queryTextLower, matcher)) {
                result.add(info.toComponentKey())
            }
        }
        return result
    }

    open class StringMatcher internal constructor() {

        // On android N and above, Collator uses ICU implementation which has a much better
        // support for non-latin locales.
        private val mCollator: Collator = Collator.getInstance().apply {
            strength = Collator.PRIMARY
            decomposition = Collator.CANONICAL_DECOMPOSITION
        }

        /**
         * Returns true if {@param query} is a prefix of {@param target}
         */
        fun matches(query: String, target: String): Boolean {
            return when (mCollator.compare(query, target)) {
                0 -> true
                // The target string can contain a modifier which would make it larger than
                // the query string (even though the length is same). If the query becomes
                // larger after appending a unicode character, it was originally a prefix of
                // the target string and hence should match.
                -1 -> mCollator.compare(query + MAX_UNICODE, target) > -1
                else -> false
            }
        }

        companion object {
            private const val MAX_UNICODE = '￿'

            @JvmStatic
            fun getInstance(): StringMatcher = StringMatcher()
        }
    }

    companion object {

        @JvmStatic
        fun matches(info: AppInfo, query: String, matcher: StringMatcher): Boolean {
            val queryLength = query.length

            val title = info.title.toString()
            val titleLength = title.length

            if (titleLength < queryLength || queryLength <= 0) {
                return false
            }

            var lastType: Int
            var thisType = Character.UNASSIGNED.toInt()
            var nextType = Character.getType(title.codePointAt(0))

            val end = titleLength - queryLength
            for (i in 0..end) {
                lastType = thisType
                thisType = nextType
                nextType = if (i < titleLength - 1)
                    Character.getType(title.codePointAt(i + 1)) else Character.UNASSIGNED.toInt()
                if (isBreak(thisType, lastType, nextType) &&
                    matcher.matches(query, title.substring(i, i + queryLength))) {
                    return true
                }
            }
            return false
        }

        /**
         * Returns true if the current point should be a break point. Following cases
         * are considered as break points:
         *      1) Any non space character after a space character
         *      2) Any digit after a non-digit character
         *      3) Any capital character after a digit or small character
         *      4) Any capital character before a small character
         */
        private fun isBreak(thisType: Int, prevType: Int, nextType: Int): Boolean {
            when (prevType) {
                Character.UNASSIGNED.toInt(),
                Character.SPACE_SEPARATOR.toInt(),
                Character.LINE_SEPARATOR.toInt(),
                Character.PARAGRAPH_SEPARATOR.toInt() -> return true
            }
            return when (thisType) {
                Character.UPPERCASE_LETTER.toInt() ->
                    if (nextType == Character.UPPERCASE_LETTER.toInt()) {
                        true
                    } else {
                        // Follow through: break point if previous was not a upper case
                        prevType != Character.UPPERCASE_LETTER.toInt()
                    }
                Character.TITLECASE_LETTER.toInt() ->
                    // Break point if previous was not a upper case
                    prevType != Character.UPPERCASE_LETTER.toInt()
                Character.LOWERCASE_LETTER.toInt() ->
                    // Break point if previous was not a letter.
                    prevType > Character.OTHER_LETTER || prevType <= Character.UNASSIGNED
                Character.DECIMAL_DIGIT_NUMBER.toInt(),
                Character.LETTER_NUMBER.toInt(),
                Character.OTHER_NUMBER.toInt() ->
                    // Break point if previous was not a number
                    !(prevType == Character.DECIMAL_DIGIT_NUMBER.toInt() ||
                            prevType == Character.LETTER_NUMBER.toInt() ||
                            prevType == Character.OTHER_NUMBER.toInt())
                Character.MATH_SYMBOL.toInt(),
                Character.CURRENCY_SYMBOL.toInt(),
                Character.OTHER_PUNCTUATION.toInt(),
                Character.DASH_PUNCTUATION.toInt() ->
                    // Always a break point for a symbol
                    true
                else -> false
            }
        }
    }
}
