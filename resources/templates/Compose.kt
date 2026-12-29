package @ID@

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.james.runtime.GuardedLong
import io.james.runtime.JamesAssets
import io.james.runtime.JamesIntegrity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val balance = GuardedLong(42, 0, 9999)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val mint = Color(0xFF82E7BB)
            var status by remember { mutableStateOf("Checking signed files…") }
            var enabled by remember { mutableStateOf(false) }
            var displayed by remember { mutableLongStateOf(balance.get()) }
            LaunchedEffect(Unit) {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        check(JamesIntegrity.awaitVerified(60000))
                        JamesAssets.read(this@MainActivity,"status.txt").toString(Charsets.UTF_8).trim()
                    }
                }
                status = result.fold({ "Release verified\n" + it }, { "Verification failed" })
                enabled = result.isSuccess
            }
            MaterialTheme(colorScheme = darkColorScheme(primary = mint)) {
                Column(Modifier.fillMaxSize().background(Color(0xFF10151C)).padding(30.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.Start) {
                    Text("JAMES   /   ANDROID", color = mint, letterSpacing = 2.sp, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))
                    Text("@APP@", color = Color.White, fontSize = 32.sp)
                    Spacer(Modifier.height(24.dp))
                    Text(status, color = Color(0xFFB9C8D5), fontSize = 17.sp, lineHeight = 28.sp)
                    Spacer(Modifier.height(28.dp))
                    Text("Guarded balance   " + displayed, color = Color.White, fontSize = 22.sp)
                    Spacer(Modifier.height(16.dp))
                    Button(enabled = enabled && displayed < 9999, onClick = {
                        JamesIntegrity.requireVerified()
                        displayed = balance.add(1)
                    }) { Text("Add 1") }
                }
            }
        }
    }
}
