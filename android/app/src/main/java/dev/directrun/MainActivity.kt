package dev.directrun

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.directrun.ui.DirectRunApp
import dev.directrun.ui.DirectRunTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            DirectRunTheme {
                DirectRunApp()
            }
        }
    }
}
