package com.muzrc.geotest.util

import android.content.Context
import android.content.res.Configuration
import com.muzrc.geotest.data.model.AppLanguage
import java.util.Locale

object LocaleHelper {

    fun wrapContext(base: Context, language: AppLanguage): Context {
        val locale = Locale.forLanguageTag(language.code)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}
