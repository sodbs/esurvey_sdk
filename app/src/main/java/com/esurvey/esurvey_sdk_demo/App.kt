package com.esurvey.esurvey_sdk_demo

import android.app.Application
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.elvishew.xlog.LogLevel
import com.elvishew.xlog.printer.file.FilePrinter
import com.elvishew.xlog.printer.file.backup.FileSizeBackupStrategy2
import com.elvishew.xlog.printer.file.naming.DateFileNameGenerator
import com.esurvey.sdk.out.ESurvey
import java.io.File


/**
 * @author: Jokerliang
 * @Desc:
 * @create: 2024-10-31 15:58
 **/
class App: Application() {

    var isPhoneLogEnabled by mutableStateOf(false)
        private set

    val phoneLogDir by lazy {
        File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "esurvey_phone_logs"
        )
    }

    private val phoneLogPrinter by lazy {
        FilePrinter.Builder(phoneLogDir.absolutePath)
            .fileNameGenerator(object : DateFileNameGenerator() {
                override fun generateFileName(logLevel: Int, timestamp: Long): String {
                    val date = super.generateFileName(logLevel, timestamp)
                    return "${BuildConfig.FLAVOR}_$date.txt"
                }
            })
            .backupStrategy(FileSizeBackupStrategy2(10 * 1024 * 1024, 3))
            .build()
    }

    private val sdkTokenLog = Regex("(sdkToken: |启动 辅助定位，开始上报==》)[^\\r\\n]+")

    override fun onCreate() {
        super.onCreate()
        ESurvey.getInstance().setOriginLogListener { level, message ->
            synchronized(this) {
                if (isPhoneLogEnabled) {
                    val safeMessage = sdkTokenLog.replace(message) { match ->
                        match.groupValues[1] + "***"
                    }
                    phoneLogPrinter.println(LogLevel.INFO, "SDK/$level", safeMessage)
                }
            }
        }
    }

    @Synchronized
    fun setPhoneLogEnabled(enabled: Boolean): Boolean {
        if (enabled) {
            if (!phoneLogDir.isDirectory && !phoneLogDir.mkdirs()) {
                return false
            }
            if (!phoneLogDir.canWrite()) {
                return false
            }
        }

        isPhoneLogEnabled = enabled
        return true
    }
}


object AppFlavor {
    const val HU_NAN = "HU_NAN"
    const val GUANG_DONG = "GUANG_DONG"
}
