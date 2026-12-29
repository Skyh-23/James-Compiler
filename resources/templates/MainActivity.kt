package @ID@

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView
import io.james.runtime.JamesAssets
import io.james.runtime.JamesIntegrity
import io.james.runtime.GuardedLong

class MainActivity : Activity() {
    private val balance = GuardedLong(42, 0, 9999)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val label = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 21f
            setPadding(32, 72, 32, 72)
            setTextColor(0xff85eabf.toInt())
            setBackgroundColor(0xff10151c.toInt())
            text = "Checking signed files…"
        }
        setContentView(label)
        Thread {
            val ready = runCatching {
                check(JamesIntegrity.awaitVerified(60000))
                JamesAssets.read(this, "status.txt").toString(Charsets.UTF_8).trim()
            }
            runOnUiThread {
                ready.onSuccess { asset ->
                    fun render() {
                        label.text = "@APP@\n\nRelease verified\n" + asset + "\n\nGuarded balance   " + balance.get() + "\nTap to add 1"
                    }
                    render()
                    label.setOnClickListener {
                        JamesIntegrity.requireVerified()
                        if (balance.get() < 9999) balance.add(1)
                        render()
                    }
                }.onFailure { label.text = "Verification failed" }
            }
        }.start()
    }
}
