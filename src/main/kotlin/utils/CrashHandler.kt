package utils

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.swing.JOptionPane
import javax.swing.SwingUtilities

/**
 * 全局崩溃捕获与日志记录工具
 * 防止应用程序由于未捕获异常而静默退出（闪退/点击无反应），并将崩溃日志写入磁盘并弹窗提示。
 */
object CrashHandler {

    private val logDir: File by lazy { AppDirectories.logsDir }

    private val crashLogFile: File by lazy {
        File(logDir, "crash.log")
    }

    fun init() {
        // 设置默认的全局未捕获异常处理器
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            handleCrash(thread, throwable)
        }
    }

    private const val MAX_LOG_BYTES = 2L * 1024L * 1024L

    private fun appendWithRotation(content: String) {
        if (crashLogFile.isFile && crashLogFile.length() >= MAX_LOG_BYTES) {
            val rotated = File(logDir, "crash.log.1")
            runCatching {
                rotated.delete()
                crashLogFile.renameTo(rotated)
            }
        }
        crashLogFile.appendText(content)
    }

    fun logError(message: String, throwable: Throwable? = null) {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        val timeStamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date())
        pw.println("[$timeStamp] ERROR: $message")
        throwable?.printStackTrace(pw)
        pw.flush()

        val logContent = sw.toString()
        System.err.println(logContent)

        try {
            appendWithRotation(logContent + "\n")
        } catch (e: Exception) {
            System.err.println("Failed to write to crash log: ${e.message}")
        }
    }

    private fun handleCrash(thread: Thread, throwable: Throwable) {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        val timeStamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date())

        pw.println("================================================================================")
        pw.println("CRASH REPORT - $timeStamp")
        pw.println("Thread: ${thread.name} (id: ${thread.threadId()})")
        pw.println("OS: ${System.getProperty("os.name")} ${System.getProperty("os.version")} (${System.getProperty("os.arch")})")
        pw.println("Java: ${System.getProperty("java.version")} (${System.getProperty("java.vendor")})")
        pw.println("User Home: ${System.getProperty("user.home")}")
        pw.println("Working Dir: ${File(".").absolutePath}")
        pw.println("--------------------------------------------------------------------------------")
        throwable.printStackTrace(pw)
        pw.println("================================================================================")
        pw.println()
        pw.flush()

        val crashReport = sw.toString()
        System.err.println(crashReport)

        // 写入崩溃日志文件
        try {
            appendWithRotation(crashReport)
        } catch (e: Exception) {
            System.err.println("Failed to write crash log to ${crashLogFile.absolutePath}: ${e.message}")
        }

        // 弹出系统级 Swing 错误对话框提示用户（注意区分 EDT 与后台线程，避免 invokeAndWait 自死锁）
        try {
            val isEnglish = runCatching {
                Locale.getDefault().language.lowercase() != "zh" &&
                    model.AppSettings.languageCode != "zh"
            }.getOrDefault(false)
            val detailReason = "${throwable::class.java.simpleName}: ${throwable.message ?: if (isEnglish) "No details" else "无详细信息"}"
            val dialogTitle = if (isEnglish) "AdbFileManager Fatal Error" else "AdbFileManager 启动/运行时错误"
            val shortMessage = if (isEnglish) {
                """
                The application encountered an unexpected fatal error and must close.
                
                Reason: $detailReason
                
                Crash log saved to:
                ${crashLogFile.absolutePath}
                """.trimIndent()
            } else {
                """
                应用程序遇到严重错误被迫停止运行。
                
                错误原因: $detailReason
                
                详细崩溃日志已保存至:
                ${crashLogFile.absolutePath}
                """.trimIndent()
            }

            if (!GraphicsEnvironmentUtils.isHeadless()) {
                val showAlert = Runnable {
                    JOptionPane.showMessageDialog(
                        null,
                        shortMessage,
                        dialogTitle,
                        JOptionPane.ERROR_MESSAGE
                    )
                }
                if (SwingUtilities.isEventDispatchThread()) {
                    showAlert.run()
                } else {
                    SwingUtilities.invokeAndWait(showAlert)
                }
            }
        } catch (_: Throwable) {
            // 忽略弹窗本身的异常，确保进程能退出
        }
    }
}

private object GraphicsEnvironmentUtils {
    fun isHeadless(): Boolean {
        return try {
            java.awt.GraphicsEnvironment.isHeadless()
        } catch (_: Throwable) {
            true
        }
    }
}
