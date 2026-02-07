package com.example.guardiansentinels

import android.app.Application
import com.example.guardiansentinels.data.KeywordManager

class GuardianApplication : Application() {

    override fun onCreate() {
        super.onCreate()

        // Inicjalizacja naszego menedżera słów kluczowych
        KeywordManager.initialize(this)
    }
}
