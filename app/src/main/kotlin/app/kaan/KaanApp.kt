package app.kaan

import android.app.Application

/** Owns the one [AppController] for the process, so an Activity restart never loses a running scan. */
class KaanApp : Application() {
    val controller: AppController by lazy { AppController(this) }
}
