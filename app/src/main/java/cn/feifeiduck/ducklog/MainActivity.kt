package cn.feifeiduck.ducklog

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import cn.feifeiduck.ducklog.auth.OAuthCallback

class MainActivity : ComponentActivity() {
    private val model by viewModels<YmovieViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        consumeIntent(intent)
        setContent { DucklogApp(model) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent) {
        val uri = intent.data ?: return
        if (uri.scheme != "ducklog" || uri.authority != "oauth" || uri.path != "/callback") return
        intent.data = null
        model.callback(OAuthCallback(uri.getQueryParameter("state"), uri.getQueryParameter("code"),
            uri.getQueryParameter("error") != null))
    }
}
