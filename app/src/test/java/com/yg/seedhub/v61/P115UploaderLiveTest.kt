package com.yg.seedhub.v61

import com.yg.seedhub.data.net.P115Uploader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Live 测试：用真实 P115Uploader 代码对真实 115 上传（仅当环境变量 CK115 存在时运行）。
 * 运行： CK115="<cookie>" ./gradlew :app:testDebugUnitTest --tests "com.yg.seedhub.v61.P115UploaderLiveTest"
 * 用于在无模拟器环境下验证上传协议端到端可用。
 */
class P115UploaderLiveTest {
    @Test
    fun liveUploadToRoot() {
        val ck = System.getenv("CK115")
        if (ck.isNullOrBlank()) { println("SKIP liveUpload: CK115 未设置"); return }
        val bytes = "1\n00:00:01,000 --> 00:00:02,000\nSeedHub live upload test\n".toByteArray()
        val fn = System.getenv("UPLOAD_NAME") ?: "__seedhub_live_test__.srt"
        runBlocking {
            val up = P115Uploader(ck)
            val r = up.uploadTo(System.getenv("TARGET_CID") ?: "0", fn, bytes)
            println("LIVE RESULT => fileId=${r.fileId} pickCode=${r.pickCode} reused=${r.reused} name=${r.fileName}")
            assertNotNull("pickCode 不应为空", r.pickCode)
            assertTrue("name 应等于传入", r.fileName == fn)
        }
    }
}
