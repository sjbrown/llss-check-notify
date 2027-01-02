package io.github.sjbrown.lineupwatch

import androidx.annotation.DrawableRes

/** The graphics for each status, made by docs/graphics/generate.js. [icon] is the one-color version. */
enum class Status(@DrawableRes val graphic: Int, @DrawableRes val icon: Int) {
    PAUSED(R.drawable.status_paused, R.drawable.ic_status_paused),
    NEW_WORK(R.drawable.status_new_work, R.drawable.ic_status_new_work),
    LOGIN_FAILED(R.drawable.status_login_failed, R.drawable.ic_status_login_failed),
    NO_CONNECTION(R.drawable.status_no_connection, R.drawable.ic_status_no_connection),
    NO_CHANGES(R.drawable.status_no_changes, R.drawable.ic_status_no_changes),
}
