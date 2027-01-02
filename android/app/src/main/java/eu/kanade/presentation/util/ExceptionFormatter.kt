package eu.kanade.presentation.util

import android.content.Context
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.util.system.isOnline
import runiyomi.originals.OriginalsProblem
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.data.source.NoResultsException
import tachiyomi.domain.source.model.SourceNotInstalledException
import tachiyomi.i18n.MR
import java.net.UnknownHostException

context(context: Context)
val Throwable.formattedMessage: String
    get() {
        when (this) {
            is HttpException -> return context.stringResource(MR.strings.exception_http, code)
            is NoResultsException -> return context.stringResource(MR.strings.no_results_found)
            is SourceNotInstalledException -> return context.stringResource(MR.strings.loader_not_implemented_error)
        }
        unknownHost?.let { host ->
            return if (!context.isOnline()) {
                context.stringResource(MR.strings.exception_offline)
            } else {
                context.stringResource(MR.strings.exception_unknown_host, host)
            }
        }
        if (this is OriginalsProblem) return message.orEmpty()
        return when (val className = this::class.simpleName) {
            "Exception", "IOException" -> message ?: className
            else -> "$className: $message"
        }
    }

/** The address that couldn't be found, or null if this is about something else. Extensions often wrap that error. */
internal val Throwable.unknownHost: String?
    get() {
        val chain = generateSequence(this) { it.cause }.take(8)
        val message = chain.firstOrNull { it is UnknownHostException }?.message
            ?: chain.firstNotNullOfOrNull { error -> error.message?.takeIf { it.startsWith(UNKNOWN_HOST) } }
            ?: return if (chain.any { it is UnknownHostException }) "" else null
        return message.removePrefix(UNKNOWN_HOST).substringBefore("\":").trim('"', ' ')
    }

private const val UNKNOWN_HOST = "Unable to resolve host"
