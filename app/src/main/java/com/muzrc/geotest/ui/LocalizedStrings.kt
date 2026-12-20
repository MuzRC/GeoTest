package com.muzrc.geotest.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.muzrc.geotest.data.model.AppLanguage
import com.muzrc.geotest.util.LocaleHelper

val LocalLocalizedContext = staticCompositionLocalOf<Context> {
    error("LocalLocalizedContext not provided")
}

@Composable
fun ProvideLocalizedLanguage(
    language: AppLanguage,
    content: @Composable () -> Unit
) {
    val baseContext = LocalContext.current
    val localizedContext = remember(baseContext, language) {
        LocaleHelper.wrapContext(baseContext, language)
    }
    CompositionLocalProvider(LocalLocalizedContext provides localizedContext) {
        content()
    }
}

@Composable
fun tr(@StringRes id: Int, vararg formatArgs: Any): String {
    val context = LocalLocalizedContext.current
    return if (formatArgs.isEmpty()) {
        context.getString(id)
    } else {
        context.getString(id, *formatArgs)
    }
}
