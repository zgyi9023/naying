package com.yg.seedhub.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.yg.seedhub.ui.screens.DetailScreen
import com.yg.seedhub.ui.screens.HomeScreen
import com.yg.seedhub.ui.screens.MeScreen
import com.yg.seedhub.ui.screens.SearchScreen
import com.yg.seedhub.ui.screens.SiteLoginScreen
import com.yg.seedhub.ui.screens.WebLogin115Screen
import com.yg.seedhub.ui.screens.WebLoginQuarkScreen
import com.yg.seedhub.ui.screens.CloudScreen

@Composable
fun AppRoot(vm: MainViewModel) {
    val ui by vm.ui.collectAsState()
    val clipboard = LocalClipboardManager.current
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(ui.message) {
        ui.message?.let {
            snackbar.currentSnackbarData?.dismiss()
            vm.consumeMessage()
            snackbar.showSnackbar(it)
        }
    }

    // 转存/解析结束事件：放在顶层消费，无论当前在详情页还是跳到了“我的”，都能用当前 Scaffold 的 Snackbar 弹出
    LaunchedEffect(ui.transferEvent) {
        ui.transferEvent?.let {
            snackbar.currentSnackbarData?.dismiss()
            vm.consumeTransferEvent()
            snackbar.showSnackbar(it)
        }
    }

    // 网络切换导致站点验证失效：自动打开验证页
    LaunchedEffect(ui.requestSiteLogin) {
        if (ui.requestSiteLogin) {
            ui.message?.let { snackbar.showSnackbar(it) }
            vm.consumeRequestSiteLogin()
            vm.openSiteLogin()
        }
    }

    val copy: (String) -> Unit = { s -> clipboard.setText(AnnotatedString(s)) }

    // 列表滚动位置：提升到常驻作用域，进详情/切页再返回时可回到原停留处
    val homeGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val searchGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()

    // 系统返回键：逐级返回（站点验证/详情/其他 Tab -> 上一级；首页才退出 App）
    // 仅在非首页启用，首页时让系统默认处理（退出）
    BackHandler(enabled = ui.screen != Screen.HOME) {
        vm.handleSystemBack()
    }

    when (ui.screen) {
        Screen.SITE_LOGIN -> {
            Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { pad ->
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().padding(pad)) {
            SiteLoginScreen(
                startUrl = vm.settings.baseUrl,
                onResult = { cookie, host -> vm.saveSiteCookie(cookie, host); vm.closeSiteLogin() },
                onBack = { vm.closeSiteLogin() }
            )
            } }
            return
        }
        Screen.LOGIN115 -> {
            Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { pad ->
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().padding(pad)) {
            WebLogin115Screen(
                onResult = { cookie -> vm.save115WebCookie(cookie) },
                onBack = { vm.close115WebLogin() }
            )
            } }
            return
        }
        Screen.LOGINQUARK -> {
            Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { pad ->
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().padding(pad)) {
            WebLoginQuarkScreen(
                onResult = { cookie -> vm.saveQuarkCookie(cookie) },
                onBack = { vm.closeQuarkLogin() }
            )
            } }
            return
        }
        Screen.DETAIL -> {
            DetailScreen(
                vm = vm,
                ui = ui,
                onBack = { vm.back() },
                onCopy = copy,
                snackbar = snackbar,
            )
            return
        }
        Screen.DOUBAN_DETAIL -> {
            Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { pad ->
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().padding(pad)) {
                    com.yg.seedhub.ui.screens.DoubanDetailScreen(vm = vm, ui = ui, onCopy = copy)
                }
            }
            return
        }
        Screen.CLOUD -> {
            // 网盘现在是独立 tab，在下方 Scaffold 内渲染，不再整屏早退
        }
        else -> {}
    }

    val tabs = listOf(
        Triple(Screen.HOME, "首页", Icons.Filled.Home),
        Triple(Screen.SEARCH, "搜索", Icons.Filled.Search),
        Triple(Screen.CLOUD, "网盘", Icons.Filled.Cloud),
        Triple(Screen.ME, "我的", Icons.Filled.Person),
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            // v6.2.1：底部导航用 surfaceContainer 底色 + 选中项主色 pill（M3 规范），
            // 与内容区形成明确分层；图标/文案/跳转逻辑不变。
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 0.dp
            ) {
                tabs.forEach { (screen, label, icon: ImageVector) ->
                    NavigationBarItem(
                        selected = ui.screen == screen,
                        onClick = {
                            vm.go(screen)
                        },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label) },
                        alwaysShowLabel = true
                    )
                }
            }
        }
    ) { pad ->
        androidx.compose.foundation.layout.Column(Modifier.padding(pad)) {
            ui.bgMessage?.let { OfflineBanner(it) }
            androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                when (ui.screen) {
                    Screen.HOME -> HomeScreen(vm, ui, Modifier.fillMaxSize(), homeGridState)
                    Screen.SEARCH -> SearchScreen(vm, ui, Modifier.fillMaxSize(), searchGridState)
                    Screen.CLOUD -> CloudScreen(vm, ui)
                    Screen.ME -> MeScreen(vm, ui, Modifier.fillMaxSize(), onCopy = copy)
                    else -> {}
                }
            }
        }
    }
}
