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
        assertEquals(
            "https://mobilelearn.chaoxing.com/v2/apis/sign/getAttendInfo?activeId=123456",
            XuexitongSignRules.attendInfoUrl("123456"),
        )
        val geoUrl = XuexitongSignRules.tencentGeocoderUrl(34.818255, 113.536781)
        assertTrue(geoUrl.startsWith("https://apis.map.qq.com/ws/geocoder/v1/?location=34.818255%2C113.536781&key="))
        assertTrue(geoUrl.endsWith("&get_poi=0"))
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
        assertTrue(XuexitongSignRules.parseSignReply("success。").ok)
        assertTrue(XuexitongSignRules.parseSignReply("Success").ok)
        assertFalse(XuexitongSignRules.parseSignReply("success2").ok)
        assertFalse(XuexitongSignRules.parseSignReply("errorLocation").ok)
        assertFalse(XuexitongSignRules.parseSignReply("validate").ok)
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

    @Test
    fun `isPreSignEnded uses activeStatus and visible text instead of raw html contains`() {
        // 真实 PC 回包（2026-12-23 09:13:49）：activeStatus=1 进行中，但 JS 注释固定含「学生端已结束」
        val pcOngoingHtml = """
            <!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Transitional//EN" "http://www.w3.org/TR/xhtml1/DTD/xhtml1-transitional.dtd">
            <html><head><title>签到</title><script src="https://example.com/a.js"></script></head>
            <body>
            <input type="hidden" id="activeStatus" value="1" />
            <div class="location"><a href="javascript:;">进行中</a><span>位置签到</span></div>
            <p>此签到需要手机提供位置信息</p>
            <!--<p th:if="${'$'}{active.isresult==1}">查看签到统计</p>-->
            <script>
            //学生端已结束，点击活动详情查看
            if(${"$"}("#activeStatus").val()==2){ alert('已结束'); }
            </script>
            </body></html>
        """.trimIndent()
        assertEquals("1", XuexitongSignRules.preSignHtmlStatus(pcOngoingHtml))
        assertFalse(XuexitongSignRules.isPreSignEnded(pcOngoingHtml))
        assertTrue(XuexitongSignRules.isPreSignPageHtml(pcOngoingHtml))

        // 属性顺序互换 value 在前
        val statusTwoHtml = """<html><head><title>签到</title></head><body><input value="2" id="activeStatus" type="hidden"/></body></html>"""
        assertEquals("2", XuexitongSignRules.preSignHtmlStatus(statusTwoHtml))
        assertTrue(XuexitongSignRules.isPreSignEnded(statusTwoHtml))

        // 真实 PC 迟到/截止回包：无 activeStatus，可见正文为「签到已结束」
        val pcEndedNoStatusHtml = """
            <html><head><title>签到</title></head><body>
            <span>12.23实验课签到</span>|<span>签到已结束</span>
            <script>// 活动已结束</script></body></html>
        """.trimIndent()
        assertTrue(XuexitongSignRules.isPreSignEnded(pcEndedNoStatusHtml))

        // 真实 legacy 截止回包：<title>提示</title>，正文「已过教师设置的截止时间 下次早点哦」
        val legacyDeadlineHtml = """
            <!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Transitional//EN">
            <html><head><title>提示</title></head><body>
            <div class="tips">已过教师设置的截止时间</div><div>下次早点哦</div>
            <script>var msg = "已结束";</script></body></html>
        """.trimIndent()
        assertTrue(XuexitongSignRules.isPreSignEnded(legacyDeadlineHtml))
        assertFalse(XuexitongSignRules.isPreSignPageHtml(legacyDeadlineHtml))

        // 安全验证页不算正常签到页，但可见正文不含结束词
        val wafHtml = """<html><head><title>安全验证</title></head><body>请完成滑块验证</body></html>"""
        assertFalse(XuexitongSignRules.isPreSignPageHtml(wafHtml))
        assertFalse(XuexitongSignRules.isPreSignEnded(wafHtml))
    }

    @Test
    fun `parseActiveInfo treats minus one placeholder coordinates as blank`() {
        val body = """
            {"data":{"otherId":4,"latitude":-1.0,"longitude":-1.0,"locationText":"计算机中心","content":"{\"locationLatitude\":\"\",\"locationLongitude\":\"\"}"}}
        """.trimIndent()
        val info = XuexitongSignRules.parseActiveInfo(body)!!
        assertEquals("", info.latitude)
        assertEquals("", info.longitude)
        assertEquals("计算机中心", info.locationText)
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

    // ───────────────────────── 回包 + 个人考勤 verdict ─────────────────────────

    @Test
    fun `verdict combines reply and personal attendance truth table`() {
        val signed = AttendStatus(AttendState.SIGNED, 1)
        val notSigned = AttendStatus(AttendState.NOT_SIGNED, 0)
        val other = AttendStatus(AttendState.OTHER, 11)

        assertEquals(SignVerdict.CONFIRMED, XuexitongSignRules.verdict(true, "success", signed))
        assertEquals(SignVerdict.ALREADY, XuexitongSignRules.verdict(false, "fail", signed))
        assertEquals(SignVerdict.ALREADY, XuexitongSignRules.verdict(false, "您已签到过了", null))
        assertEquals(SignVerdict.ALREADY, XuexitongSignRules.verdict(false, "您已签到过了", other))
        assertEquals(SignVerdict.FAILED, XuexitongSignRules.verdict(false, "您已签到过了", notSigned))
        assertEquals(SignVerdict.UNCONFIRMED, XuexitongSignRules.verdict(true, "success", notSigned))
        assertEquals(SignVerdict.UNCONFIRMED, XuexitongSignRules.verdict(true, "success", null))
        assertEquals(SignVerdict.UNCONFIRMED, XuexitongSignRules.verdict(true, "success", other))
        assertEquals(SignVerdict.FAILED, XuexitongSignRules.verdict(false, "参数错误", notSigned))
        assertEquals(SignVerdict.FAILED, XuexitongSignRules.verdict(false, "validate", null))

        assertTrue(XuexitongSignRules.counts(SignVerdict.CONFIRMED))
        assertTrue(XuexitongSignRules.counts(SignVerdict.ALREADY))
        assertFalse(XuexitongSignRules.counts(SignVerdict.UNCONFIRMED))
        assertFalse(XuexitongSignRules.counts(SignVerdict.FAILED))

        assertTrue(XuexitongSignRules.verdictLabel(SignVerdict.UNCONFIRMED).contains("不算签上"))
        assertTrue(
            XuexitongSignRules.verdictNote(SignVerdict.UNCONFIRMED, SignKind.LOCATION_SUBMIT, "success", notSigned)
                .contains("未签到"),
        )
        assertTrue(
            XuexitongSignRules.verdictNote(SignVerdict.UNCONFIRMED, SignKind.LOCATION_SUBMIT, "success", null)
                .contains("没能核到"),
        )
        assertTrue(
            XuexitongSignRules.verdictNote(SignVerdict.UNCONFIRMED, SignKind.LOCATION_SUBMIT, "success", other)
                .contains("status=11"),
        )
        assertTrue(
            XuexitongSignRules.verdictNote(SignVerdict.CONFIRMED, SignKind.LOCATION_SUBMIT, "success", signed)
                .contains("已确认签上"),
        )
        assertTrue(XuexitongSignRules.verdictNote(SignVerdict.ALREADY, SignKind.LOCATION_SUBMIT, attendAfter = signed).contains("之前就签过"))
        assertTrue(XuexitongSignRules.verdictNote(SignVerdict.FAILED, SignKind.LOCATION_SUBMIT, "参数错误").contains("参数错误"))
        assertTrue(XuexitongSignRules.verdictNote(SignVerdict.FAILED, SignKind.LOCATION_SUBMIT, "validate").contains("验证码"))
        assertTrue(XuexitongSignRules.verdictNote(SignVerdict.FAILED, SignKind.LOCATION_SUBMIT, "checkFace_123").contains("人脸"))
    }

    @Test
    fun `parseAttendStatus maps codes and rejects malformed payloads`() {
        for (code in listOf(1, 2, 3, 9)) {
            val s = XuexitongSignRules.parseAttendStatus("""{"result":1,"data":{"status":$code}}""")
            assertEquals(AttendState.SIGNED, s?.state)
            assertEquals(code, s?.code)
            assertTrue(s!!.signed)
        }
        val zero = XuexitongSignRules.parseAttendStatus("""{"result":1,"data":{"status":0}}""")
        assertEquals(AttendState.NOT_SIGNED, zero?.state)
        assertFalse(zero!!.signed)
        assertEquals("未签到", zero.label)
        assertEquals(AttendState.OTHER, XuexitongSignRules.parseAttendStatus("""{"result":1,"data":{"status":"11"}}""")?.state)
        assertEquals("特殊状态(11)", XuexitongSignRules.parseAttendStatus("""{"result":1,"data":{"status":11}}""")?.label)

        assertNull(XuexitongSignRules.parseAttendStatus("""{"result":0,"data":{"status":1}}"""))
        assertNull(XuexitongSignRules.parseAttendStatus("""{"result":1,"data":{}}"""))
        assertNull(XuexitongSignRules.parseAttendStatus("""{"result":1}"""))
        assertNull(XuexitongSignRules.parseAttendStatus("not json"))
    }

    @Test
    fun `parseTencentReverseAddress assembles street and never falls back to poi recommend`() {
        val real = """
            {"status":0,"message":"Success","request_id":"abc","result":{
              "address":"河南省郑州市中原区毓秀路",
              "address_component":{"nation":"中国","province":"河南省","city":"郑州市","district":"中原区","street":"毓秀路","street_number":""},
              "address_reference":{"town":{"title":"沟赵乡"}},
              "formatted_addresses":{"recommend":"郑州大学"}
            }}
        """.trimIndent()
        val addr = XuexitongSignRules.parseTencentReverseAddress(real)
        assertEquals("中国河南省郑州市中原区沟赵乡毓秀路", addr)
        assertFalse(addr!!.contains("郑州大学"))

        // 直辖市 province 与 city 同名时相邻去重
        val bj = """
            {"status":0,"result":{
              "address":"北京市海淀区中关村大街",
              "address_component":{"nation":"中国","province":"北京市","city":"北京市","district":"海淀区","street":"中关村大街","street_number":""}
            }}
        """.trimIndent()
        assertEquals("中国北京市海淀区中关村大街", XuexitongSignRules.parseTencentReverseAddress(bj))

        // 缺区县与街道时退回官方 address，而不是 recommend POI 名
        val noLocality = """
            {"status":0,"result":{"address":"河南省郑州市某路","address_component":{"nation":"中国","province":"河南省","city":"郑州市"},"formatted_addresses":{"recommend":"某小区"}}}
        """.trimIndent()
        assertEquals("河南省郑州市某路", XuexitongSignRules.parseTencentReverseAddress(noLocality))

        val onlyRecommend = """{"status":0,"result":{"address":"","formatted_addresses":{"recommend":"郑州大学"}}}"""
        assertNull(XuexitongSignRules.parseTencentReverseAddress(onlyRecommend))
        assertNull(XuexitongSignRules.parseTencentReverseAddress("""{"status":121,"message":"此key每日调用量已达到上限","result":null}"""))
        assertEquals("此key每日调用量已达到上限", XuexitongSignRules.parseTencentGeocoderError("""{"status":121,"message":"此key每日调用量已达到上限"}"""))
        assertNull(XuexitongSignRules.parseTencentGeocoderError(real))
    }

    @Test
    fun `activityLifecycleLabel maps numeric lifecycle codes and never claims signed`() {
        assertEquals("进行中", XuexitongSignRules.activityLifecycleLabel("1"))
        assertEquals("已结束", XuexitongSignRules.activityLifecycleLabel("2"))
        assertEquals("", XuexitongSignRules.activityLifecycleLabel(""))
        assertEquals("", XuexitongSignRules.activityLifecycleLabel("已签到"))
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
              {"id":1002,"nameOne":"第一节 签到","starttime":1734500000000,"activeType":"2","status":1},
              {"id":1003,"nameOne":"普通活动","starttime":1734400000000,"activeType":"4","status":""},
              {"id":1001,"nameOne":"线上签到","starttime":1734450000000,"activeType":"4","status":2}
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
        assertEquals("已结束", XuexitongSignRules.activityLifecycleLabel(signOnly[1].status))
        assertEquals("进行中", XuexitongSignRules.activityLifecycleLabel(signOnly[0].status))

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

    @Test
    fun `nativeUserAgent schild is derived from salt md5`() {
        val uid = "0123456789abcdef0123456789abcdef"
        val ua = XuexitongSignRules.nativeUserAgent(uid)
        assertTrue(ua.startsWith("Dalvik/2.1.0 (Linux; U; Android 16; Pixel 9 Pro"))
        assertTrue(ua.contains("(@Kalimdor)_$uid"))
        val tail = "(device:Pixel 9 Pro) Language/zh_CN com.chaoxing.mobile/ChaoXingStudy_3_6.7.4_android_phone_10940_314 (@Kalimdor)_$uid"
        val salt = "ipL\$TkeiEmfy1gTXb2XHrdLN0a@7c^vu"
        val expectedSchild = XuexitongSignRules.md5Hex("(schild:$salt) $tail")
        assertEquals(32, expectedSchild.length)
        assertTrue(ua.contains("(schild:$expectedSchild)"))
        assertFalse(ua.contains("c3a2f4e8"))
    }

    @Test
    fun `rsa chunked encrypt and public decrypt roundtrip with multi blocks`() {
        val kp = java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }.generateKeyPair()
        val pubB64 = java.util.Base64.getEncoder().encodeToString(kp.public.encoded)

        // 长文本多块公钥加密 → 私钥解密还原（验证 117 字节分块拼接）
        val longText = XuexitongSignRules.buildDeviceInfoJson("a".repeat(32), 1797986973000L) + "x".repeat(80)
        assertTrue(longText.toByteArray(Charsets.UTF_8).size > 117)
        val encB64 = XuexitongSignRules.rsaEncryptChunksBase64(longText, pubB64)
        val cipherBytes = java.util.Base64.getDecoder().decode(encB64)
        assertEquals(0, cipherBytes.size % 128)
        assertTrue(cipherBytes.size >= 256)

        val decCipher = javax.crypto.Cipher.getInstance("RSA/ECB/PKCS1Padding")
        decCipher.init(javax.crypto.Cipher.DECRYPT_MODE, kp.private)
        val recovered = StringBuilder()
        var i = 0
        while (i < cipherBytes.size) {
            recovered.append(String(decCipher.doFinal(cipherBytes.copyOfRange(i, i + 128)), Charsets.UTF_8))
            i += 128
        }
        assertEquals(longText, recovered.toString())

        // 私钥加密 clientId → 公钥 modPow 分块解密还原（验证服务端 clientId 解包）
        val clientJson = "{\"sc\":\"6acc7c8974f3e2498b43513ec7582c53\",\"_t\":\"1797986973000\",\"cid\":\"e52619cda54ee324bc413040d9f4db1a483347681\",\"pad\":\"" + "z".repeat(80) + "\"}"
        val clientPlain = clientJson.toByteArray(Charsets.UTF_8)
        val encCipher = javax.crypto.Cipher.getInstance("RSA/ECB/PKCS1Padding")
        encCipher.init(javax.crypto.Cipher.ENCRYPT_MODE, kp.private)
        val encryptedChunks = ArrayList<Byte>()
        var off = 0
        while (off < clientPlain.size) {
            val len = minOf(117, clientPlain.size - off)
            encryptedChunks.addAll(encCipher.doFinal(clientPlain.copyOfRange(off, off + len)).toList())
            off += len
        }
        val decrypted = XuexitongSignRules.rsaDecryptPublicChunksBase64(
            java.util.Base64.getEncoder().encodeToString(encryptedChunks.toByteArray()),
            pubB64,
        )
        assertEquals(clientJson, decrypted)
    }

    @Test
    fun `buildLocationResult token matches fixed key order and json literals`() {
        val jsonStr = XuexitongSignRules.buildLocationResult(
            cxcid = "c1", cxtime = "1700000000123", latText = "34.823293", lonText = "113.542222",
            address = "计算机中心", sc = "s1",
        )
        val expectedData = "{\"latitude\":34.823293,\"longitude\":113.542222,\"address\":\"计算机中心\"}"
        val expectedToken = XuexitongSignRules.md5Hex("cxcidc1" + "cxtime1700000000123" + "data" + expectedData + "s1")
        assertTrue(jsonStr.contains("\"signToken\":\"$expectedToken\""))
        assertTrue(jsonStr.contains("\"latitude\":34.823293,\"longitude\":113.542222"))
        assertTrue(jsonStr.contains("\"locType\":161"))
        assertEquals(6, XuexitongSignRules.sixDecimal(34.8).length - 3)
    }

    @Test
    fun `mergeSetCookies overwrites merges and drops deleted`() {
        val merged = XuexitongSignRules.mergeSetCookies(
            "_uid=1; vc3=old; fid=15647",
            listOf("vc3=new; Path=/; Domain=.chaoxing.com", "_d=abc; Path=/", "fid=; Max-Age=0"),
        )
        assertEquals("_uid=1; vc3=new; _d=abc", merged)
    }
}