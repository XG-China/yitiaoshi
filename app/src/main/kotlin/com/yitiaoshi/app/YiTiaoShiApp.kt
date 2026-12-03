package com.yitiaoshi.app

import android.app.Application
import android.os.StrictMode

class YiTiaoShiApp : Application() {

    override fun onCreate() {
        super.onCreate()

        // Debug 包开启 StrictMode：主线程一旦做网络/慢调用会打日志，
        // 用来保证扫描、ONVIF、SADP 全部跑在 IO 线程。
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectNetwork()
                    .detectCustomSlowCalls()
                    .penaltyLog()
                    .build(),
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .penaltyLog()
                    .build(),
            )
        }
    }
}
