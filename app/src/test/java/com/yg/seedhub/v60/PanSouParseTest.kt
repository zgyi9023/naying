package com.yg.seedhub.v60

import com.yg.seedhub.data.PanSouService
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PanSouService 纯解析单测（**不联网**）：写死响应 JSON，验证
 *  - merged_by_type 各类型展开成 PanSouItem
 *  - typeLabel 中文映射
 *  - 过滤 url 为空的项
 *  - 按类型顺序排序（quark→baidu→aliyun→115→xunlei→uc→其它），同类型保持原序
 */
class PanSouParseTest {

    private val json = """
    {
      "code": 0,
      "message": "success",
      "data": {
        "total": 5,
        "merged_by_type": {
          "baidu": [
            {"url": "https://pan.baidu.com/s/AAA", "password": "1234", "note": "流浪地球2 4K", "datetime": "2026-11-20 10:00:00", "source": "x", "images": ["http://img/1.jpg"]},
            {"url": "", "password": "", "note": "空链接应被过滤", "datetime": "", "source": "y", "images": []}
          ],
          "quark": [
            {"url": "https://pan.quark.cn/s/BBB", "password": "", "note": "流浪地球2 蓝光", "datetime": "2026-11-19 09:00:00", "source": "z", "images": []}
          ],
          "others": [
            {"url": "https://example.com/CCC", "password": null, "note": "其他资源", "datetime": "", "source": "w", "images": []}
          ],
          "foo": [
            {"url": "https://foo.bar/DDD", "password": "", "note": "未知类型", "datetime": "", "source": "v", "images": []}
          ]
        }
      }
    }
    """.trimIndent()

    @Test
    fun parsesAndFiltersAndSorts() {
        val items = PanSouService.parseResponse(JSONObject(json))

        // 1. 空 url 被过滤：总数 = baidu(1) + quark(1) + others(1) + foo(1) = 4
        assertEquals(4, items.size)

        // 2. 排序：quark 最前（quark 在 TYPE_ORDER[0]），baidu 次之，others/foo 在最后
        assertEquals("quark", items[0].type)
        assertEquals("夸克网盘", items[0].typeLabel)
        assertEquals("https://pan.quark.cn/s/BBB", items[0].url)

        assertEquals("baidu", items[1].type)
        assertEquals("百度网盘", items[1].typeLabel)

        // 3. others / foo 属于「其它」且排在 quark/baidu 之后
        val tailTypes = items.drop(2).map { it.type }.toSet()
        assertEquals(setOf("others", "foo"), tailTypes)

        // 4. 字段解析：password / note / datetime / images
        val baidu = items.first { it.type == "baidu" }
        assertEquals("1234", baidu.password)
        assertEquals("流浪地球2 4K", baidu.note)
        assertEquals("2026-11-20 10:00:00", baidu.datetime)
        assertEquals(1, baidu.images.size)
        assertEquals("http://img/1.jpg", baidu.images[0])

        // 5. 空 password 解析为 null
        assertNull(items.first { it.type == "quark" }.password)

        // 6. typeLabel 映射覆盖
        assertEquals("其他", PanSouService.typeLabel("others"))
        assertEquals("磁力", PanSouService.typeLabel("magnet"))
        assertEquals("foo", PanSouService.typeLabel("foo"))

        // 7. 所有项 url 非空
        assertTrue(items.all { it.url.isNotBlank() })
    }

    @Test
    fun emptyOrBrokenResponseYieldsEmpty() {
        assertEquals(0, PanSouService.parseResponse(JSONObject("""{"code":0,"data":{}}""")).size)
        assertEquals(0, PanSouService.parseResponse(JSONObject("""{"code":0}""")).size)
    }
}
