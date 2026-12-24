package com.yug.focusisle.debug

import android.content.Context
import androidx.compose.runtime.Composable
import com.yug.focusisle.data.local.FocusIsleDao
import androidx.lifecycle.ViewModel

class DebugToolsViewModel(
    dao: FocusIsleDao,
    context: Context
) : ViewModel()

@Composable
fun DebugToolsScreen(
    viewModel: DebugToolsViewModel,
    onBack: () -> Unit
) {
    // No-op stub for release builds
}
