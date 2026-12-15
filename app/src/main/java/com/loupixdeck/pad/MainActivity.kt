package com.loupixdeck.pad

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.loupixdeck.pad.ui.PadApp
import com.loupixdeck.pad.ui.PadViewModel
import com.loupixdeck.pad.ui.theme.LoupixPadTheme

class MainActivity : ComponentActivity() {
    private val viewModel: PadViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LoupixPadTheme {
                PadApp(viewModel)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onVisible()
    }

    override fun onStop() {
        super.onStop()
        // Rotating the phone must not cut the connection.
        if (!isChangingConfigurations) viewModel.onHidden()
    }
}
