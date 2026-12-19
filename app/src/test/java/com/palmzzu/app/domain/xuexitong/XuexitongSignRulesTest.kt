package com.palmzzu.app.domain.xuexitong

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 学习通定位签到纯规则：输入解析 / 校验 / URL / 回包判定 / 类型推断 / 两路 verdict / 抖动 / 解析。 */
class XuexitongSignRulesTest {

    // ───────────────────────── 手动输入与会话 ─────────────────────────

    @Test
    fun `parseManualInput accepts digits links and extracts optional course class ids`() {
        assertEquals("123456", XuexitongSignRules.parseManualInput(" 123456 ").activeId)
        val link = "https://mobilelearn.chaoxing.com/newsign/signDetail?activeId=987654&type=1"
        assertEquals("987654", XuexitongSignRules.parseManualInput(link).activeId)
        val full = "https://x.test/a?activeId=1234567&courseId=111&clazzid=222"
        val parsed = XuexitongSignRules.parseManualInput(full)
        assertEquals("1234567", parsed.activeId)
        assertEquals("111", parsed.courseId)
        assertEquals("222", parsed.classId)
        val primary = "https://x.test/preSign?activePrimaryId=7654321&courseId=333&classId=444"
        val p2 = XuexitongSignRules.parseManualInput(primary)
        assertEquals("7654321", p2.activeId)
        assertEquals("333", p2.courseId)
        assertEquals("444", p2.classId)
        // 认不出就不猜
        assertEquals("", XuexitongSignRules.parseManualInput("abc").activeId)
        assertEquals("", XuexitongSignRules.parseManualInput("123").activeId)
        assertEquals("", XuexitongSignRules.parseManualInput("").activeId)
    }

    @Test
    fun `signSessionOf requires both uid and fid`() {
        val ok = XuexitongSignRules.signSessionOf("foo=1; _uid=1001; fid=900; uf=abc")
        assertNotNull(ok)
        assertEquals("1001", ok!!.uid)
        assertEquals("900", ok.fid)
        val upper = XuexitongSignRules.signSessionOf("UID=2002; fid=800")
        assertEquals("2002", upper!!.uid)
        assertNull(XuexitongSignRules.signSessionOf("_uid=1001; uf=abc"))
        assertNull(XuexitongSignRules.signSessionOf("fid=900; uf=abc"))
        assertNull(XuexitongSignRules.signSessionOf(""))
        assertNull(XuexitongSignRules.signSessionOf(null))
        assertEquals("v", XuexitongSignRules.cookieValue("a=1; k=v ;b=2", "k"))
        assertNull(XuexitongSignRules.cookieValue("a=1; k= ;b=2", "k"))
    }

    // ───────────────────────── 校验 ─────────────────────────

    @Test
    fun `validateSignInput covers location submit and no submit paths`() {
        assertNull(
            XuexitongSignRules.validateSignInput("123456", "111", "222", SignKind.LOCATION_SUBMIT, "30.5", "114.3"),
        )
        // 不提交位置：不要求坐标
        assertNull(
            XuexitongSignRules.validateSignInput("123456", "111", "222", SignKind.LOCATION_NO_SUBMIT, "", ""),
        )
        assertTrue(
            XuexitongSignRules.validateSignInput("abc", "111", "222", SignKind.LOCATION_NO_SUBMIT, "", "")
                .orEmpty().contains("活动 ID"),
        )
        assertTrue(
            XuexitongSignRules.validateSignInput("123456", "1a", "222", SignKind.LOCATION_NO_SUBMIT, "", "")
                .orEmpty().contains("课程 ID"),
        )
        assertTrue(
            XuexitongSignRules.validateSignInput("123456", "111", "", SignKind.LOCATION_NO_SUBMIT, "", "")
                .orEmpty().contains("班级 ID"),
        )
        assertTrue(
            XuexitongSignRules.validateSignInput("123456", "111", "222", SignKind.LOCATION_SUBMIT, "", "114.3")
                .orEmpty().contains("纬度"),
        )
        assertTrue(
            XuexitongSignRules.validateSignInput("123456", "111", "222", SignKind.LOCATION_SUBMIT, "30.5", "x")
                .orEmpty().contains("经度"),
        )
        assertTrue(
            XuexitongSignRules.validateSignInput("123456", "111", "222", SignKind.LOCATION_SUBMIT, "91", "114.3")
                .orEmpty().contains("-90"),
        )
        assertTrue(
            XuexitongSignRules.validateSignInput("123456", "111", "222", SignKind.LOCATION_SUBMIT, "30.5", "181")
                .orEmpty().contains("-180"),
        )
        assertTrue(
            XuexitongSignRules.validateSignInput("123456", "111", "222", SignKind.LOCATION_SUBMIT, "0", "0")
                .orEmpty().contains("0"),
        )
        val unsupported = XuexitongSignRules.validateSignInput(
            "123456", "111", "222", SignKind.QRCODE, "30.5", "114.3",
        ).orEmpty()
        assertTrue(unsupported.contains("只支持定位签到"))
    }

    // ───────────────────────── URL / 参数拼装 ─────────────────────────

    @Test
    fun `signUrl builds location submit and no submit params`() {
        val submit = XuexitongSignRules.signUrl(
            activeId = "123456",
            uid = "1001",
            courseId = "111",
            classId = "222",
            kind = SignKind.LOCATION_SUBMIT,
            address = "测试 地址",
            latitude = "30.500000",
            longitude = "114.300000",
            fid = "900",
        )
        assertTrue(submit.startsWith("https://mobilelearn.chaoxing.com/pptSign/stuSignajax?"))
        assertTrue(submit.contains("activeId=123456"))
        assertTrue(submit.contains("uid=1001"))
        assertTrue(submit.contains("courseId=111"))
        assertTrue(submit.contains("classId=222"))
        assertTrue(submit.contains("address=%E6%B5%8B%E8%AF%95"))
        assertTrue(submit.contains("latitude=30.500000"))
        assertTrue(submit.contains("longitude=114.300000"))
        assertTrue(submit.contains("fid=900"))
        assertTrue(submit.contains("appType=15"))
        assertTrue(submit.contains("ifTiJiao=1"))
        assertFalse(submit.contains("clientip="))
        assertFalse(submit.contains("name="))

        // 字面 null 地址被清成空串
        val nullAddr = XuexitongSignRules.signUrl(
            activeId = "1", uid = "2", courseId = "3", classId = "4",
            kind = SignKind.LOCATION_SUBMIT, address = "null", latitude = "1", longitude = "2", fid = "9",
        )
        assertTrue(nullAddr.contains("&address=&latitude=1"))
        assertFalse(nullAddr.contains("null"))

        // 带 name 时才附 name
        val named = XuexitongSignRules.signUrl(
            activeId = "1", uid = "2", courseId = "3", classId = "4",
            kind = SignKind.LOCATION_NO_SUBMIT, name = "张三",
        )
        assertTrue(named.contains("name=%E5%BC%A0%E4%B8%89"))
        assertTrue(named.contains("&clientip="))
        assertFalse(named.contains("latitude="))
        assertFalse(named.contains("address="))
        assertFalse(named.contains("fid="))
    }

    @Test
    fun `signUrl without uid omits uid param`() {
        val url = XuexitongSignRules.signUrl(
            activeId = "9", courseId = "1", classId = "2", kind = SignKind.LOCATION_NO_SUBMIT,
        )
        assertFalse(url.contains("uid="))
        assertTrue(url.contains("activeId=9"))
    }

    @Test
    fun `preSign analysis active list and course urls match reference paths`() {
        assertEquals(
            "https://mobilelearn.chaoxing.com/widget/sign/pcStuSignController/preSign?activeId=123456",
            XuexitongSignRules.preSignPcUrl("123456"),
        )
        val legacy = XuexitongSignRules.preSignLegacyUrl("111", "222", "333", "444")
        assertTrue(legacy.startsWith("https://mobilelearn.chaoxing.com/newsign/preSign?"))
        assertTrue(legacy.contains("courseId=111"))
        assertTrue(legacy.contains("classId=222"))
        assertTrue(legacy.contains("activePrimaryId=333"))
        assertTrue(legacy.contains("general=1"))
        assertTrue(legacy.contains("uid=444"))
        assertEquals(
            "https://mobilelearn.chaoxing.com/pptSign/analysis?vs=1&DB_STRATEGY=RANDOM&aid=123456",
            XuexitongSignRules.analysisUrl("123456"),
        )
        assertEquals(
            "https://mobilelearn.chaoxing.com/pptSign/analysis2?DB_STRATEGY=RANDOM&code=abcdef1234567890abcdef1234567890",
            XuexitongSignRules.analysis2Url("abcdef1234567890abcdef1234567890"),
        )
        assertTrue(XuexitongSignRules.activeInfoUrl("5").startsWith("https://mobilelearn.chaoxing.com/v2/apis/active/getPPTActiveInfo?activeId=5"))
        val a1 = XuexitongSignRules.activeListUrl1("11", "22", 1000L)
        assertTrue(a1.contains("/v2/apis/active/student/activelist?"))
        assertTrue(a1.contains("fid=0&courseId=11&classId=22&showNotStartedActive=0&_=1000"))
        val a2 = XuexitongSignRules.activeListUrl2("11", "22", 1000L)
        assertTrue(a2.contains("/ppt/activeAPI/taskactivelist?courseId=11&classId=22&_=1000"))
        assertEquals(
            "https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&rss=1",
            XuexitongSignRules.coursesUrl(),
        )
    }

    // ───────────────────────── 回包判定 ─────────────────────────

    @Test
    fun `codeOfAnalysis extracts 32 hex code from js forms and refuses garbage`() {
        val js = "var x = 1; code = '+'a7398026df72b36c8b10bc15787d34a1'; foo()"
        assertEquals("a7398026df72b36c8b10bc15787d34a1", XuexitongSignRules.codeOfAnalysis(js))
        assertEquals("deadbeef12345678", XuexitongSignRules.codeOfAnalysis("if(1){code=deadbeef12345678&&x}"))
        assertEquals("", XuexitongSignRules.codeOfAnalysis(""))
        assertEquals("", XuexitongSignRules.codeOfAnalysis("no code here"))
        assertEquals("", XuexitongSignRules.codeOfAnalysis("code='+'short'"))
    }

    @Test
    fun `reply classifiers recognize success ended login html and rate limit`() {
        assertTrue(XuexitongSignRules.parseSignReply("success").ok)
        assertTrue(XuexitongSignRules.parseSignReply("签到成功").ok)
        assertTrue(XuexitongSignRules.parseSignReply("{\"status\":true}").ok)
        assertTrue(XuexitongSignRules.parseSignReply("1").ok)
        assertFalse(XuexitongSignRules.parseSignReply("签到失败").ok)
        assertFalse(XuexitongSignRules.parseSignReply("2").ok)
        assertFalse(XuexitongSignRules.parseSignReply("").ok)

        assertTrue(XuexitongSignRules.isEndedText("活动已结束"))
        assertTrue(XuexitongSignRules.isEndedText("不在签到时间"))
        assertFalse(XuexitongSignRules.isEndedText("success"))

        assertTrue(XuexitongSignRules.isLoggedOutReply("请先登录"))
        assertTrue(XuexitongSignRules.isLoggedOutReply(" 未登录 "))
        assertFalse(XuexitongSignRules.isLoggedOutReply("请先登录 " + "x".repeat(100)))
        assertFalse(XuexitongSignRules.isLoggedOutReply("success"))

        assertTrue(XuexitongSignRules.looksLikeHtml("<!DOCTYPE html><html>"))
        assertTrue(XuexitongSignRules.looksLikeHtml("  <html>..."))
        assertTrue(XuexitongSignRules.looksLikeHtml("<script>document.write('<head>')</script>"))
        assertFalse(XuexitongSignRules.looksLikeHtml("success"))

        assertTrue(XuexitongSignRules.isRateLimitedText("您已被限制访问，请稍后再试"))
        assertTrue(XuexitongSignRules.isRateLimitedText("API_ACCESS_BLOCKED"))
        assertFalse(XuexitongSignRules.isRateLimitedText("success"))

        assertTrue(XuexitongSignRules.isPreSignLoginText("请重新登录"))
        assertFalse(XuexitongSignRules.isPreSignLoginText("请登录 " + "x".repeat(250)))
    }

    // ───────────────────────── 签到要求 / 类型推断 ─────────────────────────

    @Test
    fun `parseActiveInfo tolerates synonyms null literals and nested content json`() {
        val body = """
            {"data":{
              "signcode":"",
              "otherId":"4",
              "ifRefreshEwm":"0",
              "content":"{\"ifPhoto\":\"0\",\"locationLatitude\":\"30.123456\",\"locationLongitude\":\"114.567890\",\"locationText\":\"测试地址\"}",
              "ifPhoto":1,
              "activeSort":"0",
              "locationText":"null"
            }}
        """.trimIndent()
        val info = XuexitongSignRules.parseActiveInfo(body)!!
        assertEquals("", info.signCode)
        assertEquals("4", info.otherId)
        assertEquals("0", info.ifRefreshEwm)
        assertEquals("1", info.ifPhoto)
        assertEquals("0", info.activeSort)
        assertEquals("30.123456", info.latitude)
        assertEquals("114.567890", info.longitude)
        assertEquals("测试地址", info.locationText)
        assertTrue(info.contentJson.contains("locationLatitude"))
        assertEquals(SignKind.LOCATION_SUBMIT, XuexitongSignRules.inferKind(info))

        val synonyms = """
            {"data":{"signCode":"abc123","otherid":"2","ifrefreshewm":"1","latitude":"null","longitude":"null","address":"A座"}}
        """.trimIndent()
        val syn = XuexitongSignRules.parseActiveInfo(synonyms)!!
        assertEquals("abc123", syn.signCode)
        assertEquals("2", syn.otherId)
        assertEquals("1", syn.ifRefreshEwm)
        assertEquals("", syn.latitude)
        assertEquals("", syn.longitude)
        assertEquals("A座", syn.locationText)

        assertNull(XuexitongSignRules.parseActiveInfo("not json"))
        assertNull(XuexitongSignRules.parseActiveInfo("[]"))
    }

    @Test
    fun `inferKind follows otherId then activeSort then signCode`() {
        fun kind(other: String = "", sort: String = "", photo: String = "", code: String = ""): SignKind? =
            XuexitongSignRules.inferKind(SignActiveInfo(otherId = other, activeSort = sort, ifPhoto = photo, signCode = code))

        assertEquals(SignKind.LOCATION_SUBMIT, kind(other = "4"))
        assertEquals(SignKind.LOCATION_SUBMIT, kind(other = "4", code = "abc"))
        assertEquals(SignKind.QRCODE, kind(other = "2"))
        assertEquals(SignKind.GESTURE, kind(other = "3"))
        assertEquals(SignKind.CODE, kind(other = "5"))
        assertEquals(SignKind.NORMAL, kind(other = "0", photo = "0"))
        assertEquals(SignKind.PHOTO_UPLOAD, kind(other = "0", photo = "1"))
        assertEquals(SignKind.FACE, kind(other = "9", sort = "5"))
        assertEquals(SignKind.QRCODE, kind(sort = "6"))
        assertEquals(SignKind.QRCODE, kind(sort = "8"))
        assertEquals(SignKind.CODE, kind(sort = "9"))
        assertEquals(SignKind.CODE, kind(sort = "9", code = "xyz"))
        assertEquals(SignKind.CODE, kind(code = "only-code"))
        assertNull(kind(other = "unknown", sort = "1"))
        assertNull(kind())
    }

    // ───────────────────────── 两路对照 verdict ─────────────────────────

    @Test
    fun `verdict combines reply and activity list truth table`() {
        assertEquals(SignVerdict.CONFIRMED, XuexitongSignRules.verdict(true, "success", "待签到", "已签到"))
        assertEquals(SignVerdict.UNCONFIRMED, XuexitongSignRules.verdict(true, "success", "待签到", "待签到"))
        assertEquals(SignVerdict.UNCONFIRMED, XuexitongSignRules.verdict(true, "success", "待签到", ""))
        assertEquals(SignVerdict.ALREADY, XuexitongSignRules.verdict(false, "fail", "待签到", "已签到"))
        assertEquals(SignVerdict.ALREADY, XuexitongSignRules.verdict(false, "您已签到过了", "待签到", ""))
        assertEquals(SignVerdict.ALREADY, XuexitongSignRules.verdict(false, "您已签到过了", "已签到", ""))
        assertEquals(SignVerdict.FAILED, XuexitongSignRules.verdict(false, "参数错误", "待签到", "待签到"))
        assertEquals(SignVerdict.FAILED, XuexitongSignRules.verdict(false, "1", "", ""))

        assertTrue(XuexitongSignRules.counts(SignVerdict.CONFIRMED))
        assertTrue(XuexitongSignRules.counts(SignVerdict.ALREADY))
        assertFalse(XuexitongSignRules.counts(SignVerdict.UNCONFIRMED))
        assertFalse(XuexitongSignRules.counts(SignVerdict.FAILED))

        val unconfirmed = XuexitongSignRules.verdictNote(SignVerdict.UNCONFIRMED, SignKind.LOCATION_SUBMIT)
        assertTrue(unconfirmed.contains("不算签上"))
        assertTrue(XuexitongSignRules.verdictLabel(SignVerdict.UNCONFIRMED).contains("不算签上"))
        assertTrue(XuexitongSignRules.verdictNote(SignVerdict.FAILED, SignKind.LOCATION_SUBMIT, "参数错误").contains("参数错误"))
    }

    // ───────────────────────── 坐标抖动 ─────────────────────────

    @Test
    fun `shiftLocation stays within expected radius and formats six decimals`() {
        val rnd = Random(42)
        var moved = 0
        repeat(60) {
            val (lat, lon) = XuexitongSignRules.shiftLocation(30.500000, 114.300000, 8.0, rnd)
            assertTrue(Regex("""^\d+\.\d{6}$""").matches(lat))
            assertTrue(Regex("""^\d+\.\d{6}$""").matches(lon))
            val d = distanceMeters(30.5, 114.3, lat.toDouble(), lon.toDouble())
            assertTrue("移动过远：$d", d <= 12.0)
            if (d > 0.0001) moved++
        }
        assertTrue(moved > 50)

        val (sameLat, sameLon) = XuexitongSignRules.shiftLocation(30.5, 114.3, 0.0, rnd)
        assertEquals("30.500000", sameLat)
        assertEquals("114.300000", sameLon)
        val (badLat, _) = XuexitongSignRules.shiftLocation(Double.NaN, 114.3, 8.0, rnd)
        assertEquals("NaN", badLat)
    }

    private fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dx = (lon2 - lon1) * 111_320.0 * cos(Math.toRadians((lat1 + lat2) / 2.0))
        val dy = (lat2 - lat1) * 111_320.0
        return sqrt(dx * dx + dy * dy)
    }

    // ───────────────────────── 课程 / 活动解析 ─────────────────────────

    @Test
    fun `parseCourses handles valid skipped and duplicate channels plus need login`() {
        val body = """
            {"result":1,"channelList":[
              {"content":{"id":"555","name":"班级名","course":{"data":[{"id":"111","name":"高等数学","teacherfactor":"张老师"}]}}},
              {"content":{"id":"666","name":"无课","course":{"data":[{"id":"","name":"坏"}]}}},
              {"content":{"id":"555","name":"重复","course":{"data":[{"id":"111","name":"高等数学"}]}}}
            ]}
        """.trimIndent()
        val ok = XuexitongSignRules.parseCourses(body) as CourseParseResult.Ok
        assertEquals(1, ok.courses.size)
        assertEquals("111", ok.courses[0].courseId)
        assertEquals("555", ok.courses[0].classId)
        assertEquals("高等数学", ok.courses[0].name)
        assertEquals("张老师", ok.courses[0].teacher)

        val login = XuexitongSignRules.parseCourses("""{"result":0,"msg":"请先登录"}""") as CourseParseResult.NeedLogin
        assertEquals("请先登录", login.message)
        val defaultLogin = XuexitongSignRules.parseCourses("""{"result":0}""") as CourseParseResult.NeedLogin
        assertTrue(defaultLogin.message.contains("会话过期"))

        assertTrue((XuexitongSignRules.parseCourses("""{"result":1,"channelList":[]}""") as CourseParseResult.Ok).courses.isEmpty())
        assertTrue(XuexitongSignRules.parseCourses("oops") is CourseParseResult.ParseFailed)
    }

    @Test
    fun `parseActivities supports both channel shapes filters sign only and sorts by time`() {
        val first = """
            {"data":{"activeList":[
              {"id":1002,"nameOne":"第一节 签到","starttime":1734500000000,"activeType":"2","status":"待签到"},
              {"id":1003,"nameOne":"普通活动","starttime":1734400000000,"activeType":"4","status":""},
              {"id":1001,"nameOne":"线上签到","starttime":1734450000000,"activeType":"4","status":"已签到"}
            ]}}
        """.trimIndent()
        assertEquals(3, XuexitongSignRules.countActivities(first))
        val all = XuexitongSignRules.parseActivities(first, "11", "22", "高数")
        assertEquals(3, all.size)
        assertEquals("1002", all[0].id)
        assertEquals(1734500000000L, all[0].startMs)
        assertEquals("11", all[0].courseId)
        assertEquals("22", all[0].classId)
        assertEquals("高数", all[0].courseName)
        assertTrue(all[0].timeText.isNotBlank())

        val signOnly = XuexitongSignRules.signInActivities(all)
        assertEquals(listOf("1002", "1001"), signOnly.map { it.id })
        assertTrue(signOnly[1].signed)
        assertFalse(signOnly[0].signed)

        val second = """{"data":[{"activeId":"2001","name":"扫码签到","type":"2","status":"待签到","time":"12-20 09:00"}]}"""
        assertEquals(1, XuexitongSignRules.countActivities(second))
        val listShape = """{"data":{"list":[{"id":"3001","nameOne":"签到","starttime":0,"activeType":"2"}]}}"""
        assertEquals(1, XuexitongSignRules.countActivities(listShape))
        val parsedList = XuexitongSignRules.parseActivities(listShape, "1", "2")
        assertEquals("3001", parsedList[0].id)
        assertEquals("", parsedList[0].timeText)

        assertEquals(0, XuexitongSignRules.countActivities("not json"))
        assertEquals(0, XuexitongSignRules.countActivities("{}"))
        assertTrue(XuexitongSignRules.parseActivities("not json", "1", "2").isEmpty())
    }
}