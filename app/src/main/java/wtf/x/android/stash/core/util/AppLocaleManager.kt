package wtf.x.android.stash.core.util

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.annotation.StringRes
import wtf.x.android.stash.R
import wtf.x.android.stash.data.model.AppLanguage
import wtf.x.android.stash.data.model.MainCategory

object AppLocaleManager {

    fun currentLanguage(context: Context): AppLanguage {
        val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
        if (locales == null || locales.isEmpty) return AppLanguage.SYSTEM
        val primary = locales[0]?.language.orEmpty()
        return when {
            primary.startsWith("zh", ignoreCase = true) -> AppLanguage.ZH
            primary.startsWith("en", ignoreCase = true) -> AppLanguage.EN
            else -> AppLanguage.SYSTEM
        }
    }

    fun applyLanguage(context: Context, language: AppLanguage) {
        val lm = context.getSystemService(LocaleManager::class.java) ?: return
        val target = when (language) {
            AppLanguage.SYSTEM -> LocaleList.getEmptyLocaleList()
            AppLanguage.ZH -> LocaleList.forLanguageTags("zh-CN")
            AppLanguage.EN -> LocaleList.forLanguageTags("en")
        }
        if (lm.applicationLocales != target) {
            lm.applicationLocales = target
        }
    }

    /**
     * Resolves a Context honoring per-app locales even when called from an Application singleton.
     */
    fun localizedContext(context: Context): Context {
        val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
        if (locales == null || locales.isEmpty) return context
        val config = Configuration(context.resources.configuration).apply {
            setLocales(locales)
        }
        return context.createConfigurationContext(config)
    }

    fun getString(context: Context, @StringRes resId: Int, vararg formatArgs: Any): String {
        val localized = localizedContext(context)
        return if (formatArgs.isEmpty()) {
            localized.getString(resId)
        } else {
            localized.getString(resId, *formatArgs)
        }
    }
}

@StringRes
fun MainCategory.labelRes(): Int = when (this) {
    MainCategory.SCENES -> R.string.nav_scenes
    MainCategory.IMAGES -> R.string.nav_images
    MainCategory.GALLERIES -> R.string.nav_galleries
    MainCategory.PERFORMERS -> R.string.nav_performers
    MainCategory.CATEGORIES -> R.string.nav_categories
}
