package com.omcut.app.export

import android.net.Uri

sealed interface ExportOutcome {
    data class Success(val uri: Uri) : ExportOutcome
    data class Failure(val message: String) : ExportOutcome
    data object Cancelled : ExportOutcome
}
