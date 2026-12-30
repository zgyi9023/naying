package com.yg.seedhub

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import com.yg.seedhub.ui.AppRoot
import com.yg.seedhub.ui.MainViewModel
import com.yg.seedhub.ui.theme.SeedHubTheme

class MainActivity : ComponentActivity() {

    private lateinit var vm: MainViewModel
    private var netCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        vm = ViewModelProvider(this)[MainViewModel::class.java]
        // 处理外部用 magnet: 打开本 App 的情况
        intent?.data?.let { handleIntent(it, vm) }

        registerNetworkWatcher()

        setContent {
            SeedHubTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppRoot(vm)
                }
            }
        }
    }

    /**
     * 监听网络切换（WiFi <-> 流量）。Cloudflare 的 cf_clearance 与公网 IP 绑定，
     * 换网络后旧的验证会失效，这里通知 ViewModel 重新探测，必要时提示重新过验证。
     */
    private fun registerNetworkWatcher() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                runOnUiThread { vm.onNetworkChanged() }
            }
        }
        netCallback = cb
        try { cm.registerNetworkCallback(req, cb) } catch (_: Exception) { }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.data?.let { handleIntent(it, vm) }
    }

    override fun onDestroy() {
        netCallback?.let {
            try {
                (getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).unregisterNetworkCallback(it)
            } catch (_: Exception) { }
        }
        netCallback = null
        super.onDestroy()
    }

    private fun handleIntent(uri: Uri, vm: MainViewModel) {
        if (uri.scheme == "magnet") {
            vm.onExternalMagnet(uri.toString())
        }
    }
}
