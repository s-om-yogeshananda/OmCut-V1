package com.omcut.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.omcut.app.editor.OmCutViewModel
import com.omcut.app.ui.OmCutApp
import com.omcut.app.ui.OmCutTheme

class MainActivity : ComponentActivity() {

    private val viewModel: OmCutViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            OmCutTheme {
                OmCutApp(viewModel)
            }
        }
    }

    override fun onStop() {
        viewModel.pausePlayback()
        super.onStop()
    }
}
