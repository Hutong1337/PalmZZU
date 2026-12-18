package com.palmzzu.app.data.xuexitong

import com.palmzzu.app.domain.xuexitong.NoticeCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 学习通通知响应解析（脱敏 fixture）+ 路径归一化 / 登录跳转判定。
 * 所有 fixture 均为虚构样例，不含真实课程、姓名或通知内容。
 */
class XuexitongParserTest {

    @Test
    fun `字段齐全的根数组解析正常`() {
        val body = """
            [
              {
                "id": "1001",
                "title": "作业提交通知",
                "content": "请在周五前提交",
                "sender": "高等数学",
                "timeText": "2026-12-16 10:00",
                "timeMillis": 1765850400000,
                "serverUnread": true,
                "category": "homework",
                "deadline": "2026-12-19 23:59",
                "attachmentName": "作业.docx",
                "attachmentUrl": "https://mooc1.chaoxing.com/work/do?x=1",
                "attachmentKind": "doc",
                "attachmentSize": "12KB"
              }
            ]
        """.trimIndent()
        val result = XuexitongParser.parse(body)
        assertTrue(result is NoticeParseResult.Ok)
        val n = (result as NoticeParseResult.Ok).notices.single()
        assertEquals("1001", n.id)
        assertEquals("作业提交通知", n.title)
        assertEquals("请在周五前提交", n.content)
        assertEquals("高等数学", n.sender)
        assertEquals("2026-12-16 10:00", n.timeText)
        assertEquals(1765850400000L, n.timeMillis)
        assertTrue(n.serverUnread)
        assertEquals(NoticeCategory.HOMEWORK, n.category)
        assertEquals("2026-12-19 23:59", n.deadline)
        assertEquals("作业.docx", n.attachmentName)
        assertEquals("https://mooc1.chaoxing.com/work/do?x=1", n.attachmentUrl)
        assertEquals("doc", n.attachmentKind)
        assertEquals("12KB", n.attachmentSize)
    }

    @Test
    fun `嵌套 data list 与同义字段名 缺字段落默认`() {
        val body = """
            {
              "status": true,
              "data": {
                "list": [
                  {
                    "noticeId": "a1",
                    "noticeTitle": "考试安排",
                    "senderName": "教务处",
                    "createTime": "2026-12-15 08:30",
                    "isRead": true,
                    "noticeType": "通知",
                    "endTime": "2026-12-20"
                  },
                  { "title": "只有标题", "category": "NEW_THING" }
                ]
              }
            }
        """.trimIndent()
        val result = XuexitongParser.parse(body)
        assertTrue(result is NoticeParseResult.Ok)
        val notices = (result as NoticeParseResult.Ok).notices
        assertEquals(2, notices.size)

        val first = notices[0]
        assertEquals("a1", first.id)
        assertEquals("考试安排", first.title)
        assertEquals("教务处", first.sender)
        assertEquals("2026-12-15 08:30", first.timeText)
        assertTrue("createTime 应能解析出毫秒", first.timeMillis > 0L)
        assertFalse("isRead=true 应映射为服务端已读", first.serverUnread)
        assertEquals(NoticeCategory.ANNOUNCEMENT, first.category)
        assertEquals("2026-12-20", first.deadline)
        assertEquals("", first.attachmentUrl)

        val second = notices[1]
        assertEquals("只有标题", second.title)
        assertEquals("", second.id)
        assertEquals(NoticeCategory.UNKNOWN, second.category)
        assertTrue("缺省 serverUnread 默认为 true", second.serverUnread)
        assertEquals(0L, second.timeMillis)
        assertNull(second.deadline)
    }

    @Test
    fun `未知分类落 UNKNOWN 数字时间戳按秒归一`() {
        val body = """[{"id":"1","title":"x","category":"weird_cat"},{"id":"2","title":"y","category":"签到"},{"id":"3","title":"z","category":"其他","timeMillis":1765850400}]"""
        val notices = (XuexitongParser.parse(body) as NoticeParseResult.Ok).notices
        assertEquals(NoticeCategory.UNKNOWN, notices[0].category)
        assertEquals(NoticeCategory.SIGNIN, notices[1].category)
        assertEquals(NoticeCategory.OTHER, notices[2].category)
        assertEquals(1765850400000L, notices[2].timeMillis)
    }

    @Test
    fun `空数组与空列表结构都是合法空列表`() {
        assertEquals(NoticeParseResult.Ok(emptyList()), XuexitongParser.parse("[]"))
        assertEquals(NoticeParseResult.Ok(emptyList()), XuexitongParser.parse("""{"code":0,"data":[]}"""))
    }

    @Test
    fun `脏数据不崩 非对象元素被跳过`() {
        val body = """[1, "x", null, {"id":"9","title":"只有标题"}, [1,2]]"""
        val result = XuexitongParser.parse(body)
        assertTrue(result is NoticeParseResult.Ok)
        val notices = (result as NoticeParseResult.Ok).notices
        assertEquals(1, notices.size)
        assertEquals("9", notices.first().id)
    }

    @Test
    fun `完全不是通知结构判失败并带原因`() {
        val notJson = XuexitongParser.parse("not json at all")
        assertTrue(notJson is NoticeParseResult.Failed)
        val noList = XuexitongParser.parse("""{"foo":"bar"}""")
        assertTrue(noList is NoticeParseResult.Failed)
        val empty = XuexitongParser.parse("   ")
        assertTrue(empty is NoticeParseResult.Failed)
    }

    @Test
    fun `登录页 HTML 与登录提示 JSON 判 LoginPage`() {
        val html = """<!DOCTYPE html><html><head><title>用户登录</title></head><body><form action="https://passport2.chaoxing.com/login"></form></body></html>"""
        assertEquals(NoticeParseResult.LoginPage, XuexitongParser.parse(html))
        assertEquals(NoticeParseResult.LoginPage, XuexitongParser.parse("""{"status":false,"msg":"请先登录"}"""))
        assertEquals(NoticeParseResult.LoginPage, XuexitongParser.parse("""{"code":401}"""))
        assertTrue(XuexitongParser.isLoginText(html))
    }

    @Test
    fun `非登录 HTML 判 Failed 而不是 LoginPage`() {
        val html = "<html><head><title>通知中心</title></head><body>hello</body></html>"
        val result = XuexitongParser.parse(html)
        assertTrue(result is NoticeParseResult.Failed)
    }

    @Test
    fun `路径归一化 http 原样 斜杠拼 mooc1-api 相对路径补斜杠`() {
        assertEquals(
            "https://example.com/a?b=1",
            XuexitongClient.normalizeUrl("https://example.com/a?b=1"),
        )
        assertEquals(
            "http://example.com/a",
            XuexitongClient.normalizeUrl("http://example.com/a"),
        )
        assertEquals(
            "https://mooc1-api.chaoxing.com/work/stu-work",
            XuexitongClient.normalizeUrl("/work/stu-work"),
        )
        assertEquals(
            "https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&rss=1",
            XuexitongClient.normalizeUrl("mycourse/backclazzdata?view=json&rss=1"),
        )
    }

    @Test
    fun `真实收件箱接口结构 字段映射与未读判定`() {
        val body = """
            {
              "status": true,
              "notices": {
                "lastPage": 0,
                "lastGetId": "LASTID",
                "list": [
                  {
                    "idCode": "ABC123",
                    "title": "作业:《高等数学》第3章",
                    "content": "课程名称：高等数学\r作业名称：第3章\r结束时间：2026-12-20 23:59",
                    "createrName": "学习通知",
                    "sendTime": "2026-12-15 17:55:48",
                    "insertTime": 1797328548000,
                    "isread": 0,
                    "rtf_content": "<p>课程名称：高等数学</p><p>作业名称：第3章</p>",
                    "attachment": "[{\"attachmentType\":25,\"att_web\":{\"url\":\"https://mooc1-api.chaoxing.com/examApi/intoexamorwork?taskrefId=1\",\"title\":\"第3章\",\"examOrWork\":\"work\"}}]"
                  },
                  {
                    "idCode": "DEF456",
                    "title": "考试通知",
                    "content": "",
                    "createrName": "学习通知",
                    "sendTime": "2026-12-14 16:00:03",
                    "insertTime": 1797235203000,
                    "isread": 1,
                    "rtf_content": "<p>考试名称：期末</p>"
                  }
                ]
              },
              "folders": []
            }
        """.trimIndent()
        val result = XuexitongParser.parse(body)
        assertTrue(result is NoticeParseResult.Ok)
        val notices = (result as NoticeParseResult.Ok).notices
        assertEquals(2, notices.size)

        val first = notices[0]
        assertEquals("ABC123", first.id)
        assertEquals("作业:《高等数学》第3章", first.title)
        assertEquals("课程名称：高等数学\n作业名称：第3章\n结束时间：2026-12-20 23:59", first.content)
        assertEquals("学习通知", first.sender)
        assertEquals("2026-12-15 17:55:48", first.timeText)
        assertEquals(1797328548000L, first.timeMillis)
        assertTrue("isread=0 应为服务端未读", first.serverUnread)
        assertEquals(NoticeCategory.HOMEWORK, first.category)
        assertEquals("第3章", first.attachmentName)
        assertEquals("https://mooc1-api.chaoxing.com/examApi/intoexamorwork?taskrefId=1", first.attachmentUrl)
        assertEquals("work", first.attachmentKind)

        val second = notices[1]
        assertEquals("DEF456", second.id)
        assertEquals(NoticeCategory.ANNOUNCEMENT, second.category)
        assertFalse("isread=1 应为服务端已读", second.serverUnread)
        assertEquals("考试名称：期末", second.content)
        assertEquals("", second.attachmentUrl)
    }

    @Test
    fun `真实结构 置顶与紧急列表合并去重 空列表合法 失败带接口文案`() {
        val body = """
            {
              "status": true,
              "topNotices": [{"idCode":"T1","title":"置顶通知","isread":0}],
              "urgentNotices": [{"idCode":"U1","title":"紧急未读","isread":0},{"idCode":"T1","title":"置顶通知","isread":0}],
              "notices": {"list": [{"idCode":"U1","title":"紧急未读","isread":0},{"idCode":"N1","title":"普通通知","isread":1}]}
            }
        """.trimIndent()
        val notices = (XuexitongParser.parse(body) as NoticeParseResult.Ok).notices
        assertEquals(listOf("T1", "U1", "N1"), notices.map { it.id })

        assertEquals(
            NoticeParseResult.Ok(emptyList()),
            XuexitongParser.parse("""{"status":true,"notices":{"list":[]},"folders":[]}"""),
        )
        val busy = XuexitongParser.parse("""{"status":false,"msg":"系统繁忙"}""")
        assertTrue(busy is NoticeParseResult.Failed)
        assertTrue((busy as NoticeParseResult.Failed).reason.contains("系统繁忙"))
    }

    @Test
    fun `登录跳转判定 passport 与 login 算登录页 普通地址不算`() {
        assertTrue(XuexitongClient.isLoginLocation("https://passport2.chaoxing.com/login?fid=0"))
        assertTrue(XuexitongClient.isLoginLocation("https://notice.chaoxing.com/login"))
        assertTrue(XuexitongClient.isLoginLocation(null))
        assertFalse(XuexitongClient.isLoginLocation("https://notice.chaoxing.com/pc/notice/getNoticeList"))
    }
}
