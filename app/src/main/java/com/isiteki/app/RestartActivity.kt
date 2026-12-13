package com.isiteki.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process

/**
 * Reinicia el proceso de la app tras restaurar una copia (D-046). Vive en su propio proceso
 * (`:restart`, sin interfaz): mata el principal, abre la app y se cierra. Al arrancar de nuevo,
 * `IsitekiApp` coloca la base restaurada antes de que Room la abra.
 */
class RestartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mainPid = intent.getIntExtra(EXTRA_PID, -1)
        if (mainPid > 0) Process.killProcess(mainPid)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
        Runtime.getRuntime().exit(0)
    }

    companion object {
        private const val EXTRA_PID = "main_pid"

        /** Nombre del proceso, tal como lo declara el manifiesto. */
        const val PROCESS_SUFFIX = ":restart"

        /** Cierra la app entera y la vuelve a abrir desde cero. */
        fun restart(activity: Activity) {
            activity.startActivity(
                Intent(activity, RestartActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(EXTRA_PID, Process.myPid()),
            )
            activity.finishAffinity()
            Runtime.getRuntime().exit(0)
        }

        /** Si este proceso es el de reinicio: ahí la app no abre bases ni vigila nada. */
        fun isRestartProcess(context: Context): Boolean = currentProcessName(context).endsWith(PROCESS_SUFFIX)

        private fun currentProcessName(context: Context): String =
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                android.app.Application.getProcessName()
            } else {
                runCatching { java.io.File("/proc/self/cmdline").readText().trim('\u0000', ' ') }.getOrDefault(context.packageName)
            }
    }
}
