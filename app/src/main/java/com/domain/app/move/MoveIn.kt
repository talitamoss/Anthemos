package com.domain.app.move

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * The new Anthemos's side of a move ([Move]): the old one opens this with
 * its file; it's kept, and this process ends, so it's put in place at the
 * next start, before anything is opened. Ending at once lost the result and
 * the restart (2.56), so it ends a moment after answering.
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
                    Toast.makeText(this, "Moved. Open the new Anthemos to finish.", Toast.LENGTH_LONG).show()
                    setResult(RESULT_OK)
                    finish()
                    Handler(Looper.getMainLooper()).postDelayed({ exitProcess(0) }, 1500)
                }
            }
        }
    }
}
