package com.domain.app.move

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * The new Anthemos's side of a move ([Move]): the old one opens this with
 * its file; it's kept, and Anthemos restarts so it's put in place before
 * anything is opened.
 */
class MoveIn : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.data
        val from = callingPackage
        if (uri == null) return finish()
        thread {
            val result = runCatching { Move.stage(this, from, uri) }
            runOnUiThread {
                result.onFailure {
                    Toast.makeText(this, "Couldn't move: ${it.message}", Toast.LENGTH_LONG).show()
                    setResult(RESULT_CANCELED)
                    finish()
                }.onSuccess {
                    setResult(RESULT_OK)
                    finish()
                    // A fresh start, so the move is in place before anything opens.
                    packageManager.getLaunchIntentForPackage(packageName)?.let {
                        startActivity(Intent.makeRestartActivityTask(it.component))
                    }
                    exitProcess(0)
                }
            }
        }
    }
}
