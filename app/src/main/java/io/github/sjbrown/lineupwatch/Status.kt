package io.github.sjbrown.lineupwatch

import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import io.github.sjbrown.lineupwatch.core.Headline

/** The graphics for each headline, made by docs/graphics/generate.js. [icon] is the one-color version. */
enum class Status(@DrawableRes val graphic: Int, @DrawableRes val icon: Int, @ColorRes val color: Int) {
    PAUSED(R.drawable.status_paused, R.drawable.ic_status_paused, R.color.status_gray),
    NEW_WORK(R.drawable.status_new_work, R.drawable.ic_status_new_work, R.color.status_red),
    LOGIN_FAILED(R.drawable.status_login_failed, R.drawable.ic_status_login_failed, R.color.status_amber),
    NO_CONNECTION(R.drawable.status_no_connection, R.drawable.ic_status_no_connection, R.color.status_gray),
    NO_CHANGES(R.drawable.status_no_changes, R.drawable.ic_status_no_changes, R.color.status_blue);

    companion object {
        fun of(headline: Headline) = when (headline) {
            Headline.PAUSED -> PAUSED
            Headline.CHANGED -> NEW_WORK
            Headline.LOGIN_FAILED -> LOGIN_FAILED
            Headline.NO_CONNECTION -> NO_CONNECTION
            Headline.NO_CHANGES -> NO_CHANGES
        }
    }
}
