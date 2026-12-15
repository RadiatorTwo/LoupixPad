package com.loupixdeck.pad

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.loupixdeck.pad.ui.StartScreen
import com.loupixdeck.pad.ui.theme.LoupixPadTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LoupixPadTheme {
                StartScreen()
            }
        }
    }
}
