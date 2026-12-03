package com.yitiaoshi.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.yitiaoshi.app.ui.AppNav
import com.yitiaoshi.app.ui.theme.YiTiaoShiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val demo = intent?.getBooleanExtra("demo", false) == true
        setContent {
            YiTiaoShiTheme {
                AppNav(demo = demo)
            }
        }
    }
}
