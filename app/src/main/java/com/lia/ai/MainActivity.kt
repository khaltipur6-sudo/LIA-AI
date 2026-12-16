package com.lia.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lia.ai.control.ReminderReceiver
import com.lia.ai.ui.LiaApp
import com.lia.ai.ui.LiaTheme
import com.lia.ai.ui.LiaViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ReminderReceiver.ensureChannel(this)
        setContent {
            val vm: LiaViewModel = viewModel()
            LiaTheme(vm.settings.theme) {
                LiaApp(vm)
            }
        }
    }
}
