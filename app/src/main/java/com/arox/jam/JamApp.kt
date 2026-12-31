package com.arox.jam

import android.app.Application
import com.arox.jam.data.JamRepository
import com.arox.jam.server.YouTubeApi

class JamApp : Application() {
    lateinit var repo: JamRepository
        private set
    lateinit var api: YouTubeApi
        private set

    /** Set while [JamService] runs, so the UI can send skip / pause to it. */
    @Volatile
    var service: JamService? = null

    override fun onCreate() {
        super.onCreate()
        repo = JamRepository(this)
        api = YouTubeApi { repo.settings.value.apiKey }
    }
}
