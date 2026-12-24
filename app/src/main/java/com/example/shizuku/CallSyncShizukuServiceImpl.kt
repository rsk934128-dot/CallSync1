package com.example.shizuku

import android.content.Context
import androidx.annotation.Keep
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.system.exitProcess

@Keep
class CallSyncShizukuServiceImpl() : ICallSyncShizukuService.Stub() {

  @Keep
  @Suppress("UNUSED_PARAMETER")
  constructor(context: Context) : this()

  override fun runShellCommand(command: String): String {
    return try {
      val process =
        ProcessBuilder("sh", "-c", command)
          .redirectErrorStream(true)
          .start()
      val output =
        BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
          reader.readText().trim()
        }
      val exitCode = process.waitFor()
      if (exitCode == 0) {
        "OK:$output"
      } else {
        "ERR($exitCode):$output"
      }
    } catch (e: Exception) {
      "ERR(-1):${e.message.orEmpty()}"
    }
  }

  override fun destroy() {
    exitProcess(0)
  }
}
