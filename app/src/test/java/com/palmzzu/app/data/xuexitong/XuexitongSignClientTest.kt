package com.palmzzu.app.data.xuexitong

import com.palmzzu.app.domain.xuexitong.AttendState
import com.palmzzu.app.domain.xuexitong.AttendStatus
import com.palmzzu.app.domain.xuexitong.SignActiveInfo
import com.palmzzu.app.domain.xuexitong.SignActivity
import com.palmzzu.app.domain.xuexitong.SignCourse
import com.palmzzu.app.domain.xuexitong.SignFetchResult
import com.palmzzu.app.domain.xuexitong.SignKind
import com.palmzzu.app.domain.xuexitong.SignReply
import com.palmzzu.app.domain.xuexitong.XuexitongSignRules
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 定位签到客户端：用假 OkHttp 拦截器钉住请求次数 / UA / Referer / URL 与各分类结果。 */
class XuexitongSignClientTest {

    private data class FakeResponse(
        val code: Int = 200,
        val body: String = "",
        val location: String? = null,
        val throwIo: String? = null,
        val setCookies: List<String> = emptyList(),
    )

    private class FakeServer : Interceptor {
        val requests = mutableListOf<Request>()
        private val queue = ArrayDeque<FakeResponse>()
        fun enqueue(
            code: Int = 200,
            body: String = "",
            location: String? = null,
            throwIo: String? = null,
            setCookies: List<String> = emptyList(),
        ) {
            queue.addLast(FakeResponse(code, body, location, throwIo, setCookies))
        }

        override fun intercept(chain: Interceptor.Chain): Response {
            val req = chain.request()
            requests += req
            val r = if (queue.isEmpty()) FakeResponse(500, "no script") else queue.removeFirst()
            if (r.throwIo != null) throw IOException(r.throwIo)
            val b = Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(r.code)
                .message("MSG")
                .body(r.body.toResponseBody("application/json; charset=utf-8".toMediaTypeOrNull()))
            if (r.location != null) b.header("Location", r.location)
            r.setCookies.forEach { b.addHeader("Set-Cookie", it) }
            return b.build()
        }
    }

    private val testKeyPair = java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }.generateKeyPair()
    private val testPubB64: String = java.util.Base64.getEncoder().encodeToString(testKeyPair.public.encoded)

    private fun nativeSessionReply(name: String = "张三", cid: String = "cid-abc-123", sc: String = "sc-xyz-789"): String {
        val payload = "{\"sc\":\"$sc\",\"_t\":\"1700000000000\",\"cid\":\"$cid\"}".toByteArray(Charsets.UTF_8)
        val cipher = javax.crypto.Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, testKeyPair.private)
        val clientId = java.util.Base64.getEncoder().encodeToString(cipher.doFinal(payload))
        return "{\"result\":1,\"msg\":{\"name\":\"$name\",\"clientId\":\"$clientId\"}}"
    }

    private fun newClient(server: FakeServer, submitDelayMs: Long = 0L): XuexitongSignClient {
        val ok = OkHttpClient.Builder()
            .addInterceptor(server)
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        return XuexitongSignClient(ok, submitDelayMs = submitDelayMs, locationRsaPublicKeyB64 = testPubB64)
    }

    private fun formMap(req: Request): Map<String, String> {
        val fb = req.body as okhttp3.FormBody
        return (0 until fb.size).associate { fb.name(it) to fb.value(it) }
    }

    private val coursesJson = """
        {"result":1,"channelList":[
          {"content":{"id":"55","course":{"data":[{"id":"11","name":"高数","teacherfactor":"张"}]}}}
        ]}
    """.trimIndent()

    private val infoJson = """
        {"data":{"otherId":"4","ifRefreshEwm":"0","content":"{\"locationLatitude\":\"30.1\",\"locationLongitude\":\"114.2\",\"locationText\":\"A座\"}"}}
    """.trimIndent()

    private val activeListOne = """
        {"data":{"activeList":[
          {"id":1002,"nameOne":"第一节 签到","starttime":1734500000000,"activeType":"2","status":"待签到"},
          {"id":1003,"nameOne":"普通活动","starttime":1734400000000,"activeType":"4","status":""}
        ]}}
    """.trimIndent()

    private val activeListTwo = """
        {"data":{"list":[
          {"id":"3001","nameOne":"扫码签到","starttime":1734500000000,"activeType":"2","status":"待签到"}
        ]}}
    """.trimIndent()

    // ───────────────────────── 课程 ─────────────────────────

    @Test
    fun `fetchCourses retries once on io error then parses with expected headers`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(throwIo = "boom")
        server.enqueue(body = coursesJson)
        val client = newClient(server)
        val ok = client.fetchCourses("_uid=1; fid=2") as SignFetchResult.Ok<List<SignCourse>>
        assertEquals(1, ok.data.size)
        assertEquals("11", ok.data[0].courseId)
        assertEquals("55", ok.data[0].classId)
        assertEquals(2, server.requests.size)
        val req = server.requests[1]
        assertEquals("https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&rss=1", req.url.toString())
        assertEquals("_uid=1; fid=2", req.header("Cookie"))
        assertEquals("https://mooc1.chaoxing.com/", req.header("Referer"))
        assertEquals(XuexitongSignRules.WEB_UA, req.header("User-Agent"))
    }

    @Test
    fun `fetchCourses maps need login html rate limit and blank cookie`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(body = """{"result":0,"msg":"请先登录"}""")
        assertTrue(newClient(server).fetchCourses("c") is SignFetchResult.NeedLogin)

        server.enqueue(body = "<html><head><title>用户登录</title></head></html>")
        assertTrue(newClient(server).fetchCourses("c") is SignFetchResult.NeedLogin)

        server.enqueue(body = """{"result":0,"msg":"x"}""")
        assertTrue(newClient(server).fetchCourses("c") is SignFetchResult.NeedLogin)

        server.enqueue(body = "您已被限制访问")
        assertTrue(newClient(server).fetchCourses("c") is SignFetchResult.RateLimited)

        val before = server.requests.size
        assertTrue(newClient(server).fetchCourses("") is SignFetchResult.NeedLogin)
        assertEquals(before, server.requests.size)
    }

    // ───────────────────────── 签到要求 ─────────────────────────

    @Test
    fun `fetchActiveInfo rejects invalid id without request`(): Unit = runBlocking {
        val server = FakeServer()
        val res = newClient(server).fetchActiveInfo("cookies", "abc")
        assertTrue(res is SignFetchResult.Rejected)
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun `fetchActiveInfo parses info and retries read only on io error`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(throwIo = "reset")
        server.enqueue(body = infoJson)
        val ok = newClient(server).fetchActiveInfo("_uid=1; fid=2", "123456") as SignFetchResult.Ok<SignActiveInfo>
        assertEquals("4", ok.data.otherId)
        assertEquals("30.1", ok.data.latitude)
        assertEquals("114.2", ok.data.longitude)
        assertEquals("A座", ok.data.locationText)
        assertEquals(2, server.requests.size)
        val req = server.requests[1]
        assertEquals("https://mobilelearn.chaoxing.com/v2/apis/active/getPPTActiveInfo?activeId=123456", req.url.toString())
        assertEquals(XuexitongSignRules.NATIVE_UA, req.header("User-Agent"))
        assertEquals("https://mobilelearn.chaoxing.com/", req.header("Referer"))
        assertEquals("_uid=1; fid=2", req.header("Cookie"))
    }

    @Test
    fun `fetchActiveInfo classifies redirects http errors rate limit and html`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(code = 302, location = "https://passport2.chaoxing.com/login?fid=1")
        assertTrue(newClient(server).fetchActiveInfo("c", "123456") is SignFetchResult.NeedLogin)

        server.enqueue(code = 302, location = "https://example.com/other")
        assertTrue(newClient(server).fetchActiveInfo("c", "123456") is SignFetchResult.NetworkError)

        server.enqueue(code = 403)
        assertTrue(newClient(server).fetchActiveInfo("c", "123456") is SignFetchResult.NeedLogin)

        val before = server.requests.size
        server.enqueue(code = 500)
        assertTrue(newClient(server).fetchActiveInfo("c", "123456") is SignFetchResult.NetworkError)
        assertEquals(1, server.requests.size - before) // 5xx 不重试

        server.enqueue(body = "您已被限制访问")
        assertTrue(newClient(server).fetchActiveInfo("c", "123456") is SignFetchResult.RateLimited)

        server.enqueue(body = "<html><head><title>用户登录</title></head></html>")
        assertTrue(newClient(server).fetchActiveInfo("c", "123456") is SignFetchResult.NeedLogin)

        server.enqueue(body = "<html><head><title>安全验证</title></head></html>")
        assertTrue(newClient(server).fetchActiveInfo("c", "123456") is SignFetchResult.ParseFailed)

        server.enqueue(body = "not json")
        assertTrue(newClient(server).fetchActiveInfo("c", "123456") is SignFetchResult.ParseFailed)
    }

    // ───────────────────────── 活动列表（双通道） ─────────────────────────

    @Test
    fun `fetchActiveList uses channel one when non empty and filters non sign`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(body = activeListOne)
        val ok = newClient(server).fetchActiveList("c", "11", "22") as SignFetchResult.Ok<List<SignActivity>>
        assertEquals(listOf("1002"), ok.data.map { it.id })
        assertEquals(1, server.requests.size)
        assertEquals(XuexitongSignRules.NATIVE_UA, server.requests[0].header("User-Agent"))
        assertTrue(server.requests[0].url.toString().contains("/v2/apis/active/student/activelist?"))
    }

    @Test
    fun `fetchActiveList falls back to ios channel when first is empty or http fails`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(body = """{"data":{"activeList":[]}}""")
        server.enqueue(body = activeListTwo)
        val ok = newClient(server).fetchActiveList("c", "11", "22") as SignFetchResult.Ok<List<SignActivity>>
        assertEquals(listOf("3001"), ok.data.map { it.id })
        assertEquals(2, server.requests.size)
        assertEquals(XuexitongSignRules.NATIVE_UA, server.requests[0].header("User-Agent"))
        assertEquals(XuexitongSignRules.IOS_UA, server.requests[1].header("User-Agent"))
        assertTrue(server.requests[1].url.toString().contains("/ppt/activeAPI/taskactivelist?courseId=11&classId=22"))

        // 第一条 500（不重试）→ 第二条成功
        val s2 = FakeServer()
        s2.enqueue(code = 500)
        s2.enqueue(body = activeListTwo)
        val ok2 = newClient(s2).fetchActiveList("c", "11", "22") as SignFetchResult.Ok<List<SignActivity>>
        assertEquals(1, ok2.data.size)
        assertEquals(2, s2.requests.size)
    }

    @Test
    fun `fetchActiveList channel one non sign only returns empty without fallback`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(body = """{"data":{"activeList":[{"id":1,"nameOne":"普通活动","activeType":"4"}]}}""")
        val ok = newClient(server).fetchActiveList("c", "11", "22") as SignFetchResult.Ok<List<SignActivity>>
        assertTrue(ok.data.isEmpty())
        assertEquals(1, server.requests.size)
    }

    @Test
    fun `fetchActiveList stops on login and rate limit and reports combined failure`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(code = 302, location = "https://passport2.chaoxing.com/login")
        assertTrue(newClient(server).fetchActiveList("c", "11", "22") is SignFetchResult.NeedLogin)
        assertEquals(1, server.requests.size)

        server.enqueue(body = "您已被限制访问")
        assertTrue(newClient(server).fetchActiveList("c", "11", "22") is SignFetchResult.RateLimited)
        assertEquals(2, server.requests.size)

        server.enqueue(code = 500)
        server.enqueue(code = 500)
        val failed = newClient(server).fetchActiveList("c", "11", "22")
        val hint = (failed as SignFetchResult.ParseFailed).message
        assertTrue(hint.contains("两条活动列表接口都没成功"))
        assertTrue(hint.contains("①"))
        assertTrue(hint.contains("②"))

        val before = server.requests.size
        assertTrue(newClient(server).fetchActiveList("c", "11", "bad") is SignFetchResult.Rejected)
        assertEquals(before, server.requests.size)
    }

    // ───────────────────────── 个人考勤状态 / 地址反解析 ─────────────────────────

    @Test
    fun `fetchAttendStatus requests attend info with cookie and native ua and parses status`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(body = """{"result":1,"data":{"status":1}}""")
        val ok = newClient(server).fetchAttendStatus("_uid=1; fid=2", "123456") as SignFetchResult.Ok<AttendStatus>
        assertEquals(AttendState.SIGNED, ok.data.state)
        assertEquals(1, server.requests.size)
        val req = server.requests[0]
        assertEquals("https://mobilelearn.chaoxing.com/v2/apis/sign/getAttendInfo?activeId=123456", req.url.toString())
        assertEquals("_uid=1; fid=2", req.header("Cookie"))
        assertEquals(XuexitongSignRules.NATIVE_UA, req.header("User-Agent"))

        server.enqueue(body = """{"result":1,"data":{"status":0}}""")
        val notSigned = newClient(server).fetchAttendStatus("c", "123456") as SignFetchResult.Ok<AttendStatus>
        assertEquals(AttendState.NOT_SIGNED, notSigned.data.state)
    }

    @Test
    fun `fetchAttendStatus classifies login rate limit parse failure and invalid id`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(code = 302, location = "https://passport2.chaoxing.com/login")
        assertTrue(newClient(server).fetchAttendStatus("c", "123456") is SignFetchResult.NeedLogin)

        server.enqueue(body = "<html><head><title>用户登录</title></head></html>")
        assertTrue(newClient(server).fetchAttendStatus("c", "123456") is SignFetchResult.NeedLogin)

        server.enqueue(body = "<html><head><title>安全验证</title></head></html>")
        assertTrue(newClient(server).fetchAttendStatus("c", "123456") is SignFetchResult.ParseFailed)

        server.enqueue(body = "您已被限制访问")
        assertTrue(newClient(server).fetchAttendStatus("c", "123456") is SignFetchResult.RateLimited)

        server.enqueue(body = "请先登录")
        assertTrue(newClient(server).fetchAttendStatus("c", "123456") is SignFetchResult.NeedLogin)

        server.enqueue(body = """{"result":0}""")
        assertTrue(newClient(server).fetchAttendStatus("c", "123456") is SignFetchResult.ParseFailed)

        val before = server.requests.size
        assertTrue(newClient(server).fetchAttendStatus("", "123456") is SignFetchResult.NeedLogin)
        assertTrue(newClient(server).fetchAttendStatus("c", "abc") is SignFetchResult.Rejected)
        assertEquals(before, server.requests.size)
    }

    @Test
    fun `reverseGeocodeAddress converts bd09 to gcj02 and never sends cookies to tencent`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(
            body = """{"status":0,"result":{"address":"河南省郑州市中原区毓秀路","address_component":{"nation":"中国","province":"河南省","city":"郑州市","district":"中原区","street":"毓秀路"},"address_reference":{"town":{"title":"沟赵乡"}}}}""",
        )
        val ok = newClient(server).reverseGeocodeAddress("34.824478", "113.543230") as SignFetchResult.Ok<String>
        assertEquals("中国河南省郑州市中原区沟赵乡毓秀路", ok.data)
        assertEquals(1, server.requests.size)
        val req = server.requests[0]
        assertEquals("apis.map.qq.com", req.url.host)
        assertEquals("/ws/geocoder/v1/", req.url.encodedPath)
        assertEquals("34.818255,113.536781", req.url.queryParameter("location"))
        assertEquals("0", req.url.queryParameter("get_poi"))
        assertEquals(XuexitongSignRules.TENCENT_GEOCODER_KEY, req.url.queryParameter("key"))
        assertEquals(null, req.header("Cookie"))
        assertEquals(null, req.header("Referer"))

        // 腾讯业务错误（如配额超限）把 message 透传给上层展示
        server.enqueue(body = """{"status":121,"message":"此key每日调用量已达到上限","result":null}""")
        val quota = newClient(server).reverseGeocodeAddress("34.8", "113.5")
        assertTrue(quota is SignFetchResult.ParseFailed)
        assertTrue((quota as SignFetchResult.ParseFailed).message.contains("此key每日调用量已达到上限"))

        val before = server.requests.size
        assertTrue(newClient(server).reverseGeocodeAddress("abc", "113.5") is SignFetchResult.Rejected)
        assertEquals(before, server.requests.size)
    }

    // ───────────────────────── 预签到 ─────────────────────────

    @Test
    fun `preSign refreshes native session merges set-cookie and never blocks on ended pages`(): Unit = runBlocking {
        val server = FakeServer()
        // 首次：先 POST userLogin4Uname 刷新设备绑定 Cookie，再打 /newsign/preSign（进行中 HTML 带注释「学生端已结束」）
        server.enqueue(
            body = nativeSessionReply(),
            setCookies = listOf("vc3=new_vc3; Path=/; Domain=.chaoxing.com", "_d=new_d; Path=/"),
        )
        server.enqueue(
            body = """<html><head><title>签到</title></head><body><input id="activeStatus" value="1"/>此签到需要手机提供位置信息<script>//学生端已结束</script></body></html>""",
        )
        val client = newClient(server)
        assertTrue(client.preSign("_uid=1001; vc3=old_vc3", "1001", "111", "222", "123456") is SignFetchResult.Ok)
        assertEquals(2, server.requests.size)
        assertEquals("POST", server.requests[0].method)
        assertEquals(XuexitongSignRules.URL_USER_LOGIN_4U, server.requests[0].url.toString())
        assertTrue(server.requests[0].header("Cookie").orEmpty().contains("_uid=1001"))
        assertEquals("GET", server.requests[1].method)
        assertTrue(server.requests[1].url.toString().startsWith("https://mobilelearn.chaoxing.com/newsign/preSign?"))
        assertTrue(server.requests[1].url.toString().contains("activePrimaryId=123456"))
        assertTrue(server.requests[1].header("Cookie").orEmpty().contains("vc3=new_vc3"))
        assertTrue(server.requests[1].header("Cookie").orEmpty().contains("_d=new_d"))
        assertTrue(server.requests[1].header("User-Agent").orEmpty().startsWith("Dalvik/"))

        // 缓存命中：同一原始 Cookie 再次预签不再重复刷 userLogin4Uname
        server.enqueue(body = """<html><head><title>签到</title></head><body>签到已结束</body></html>""")
        assertTrue(client.preSign("_uid=1001; vc3=old_vc3", "1001", "111", "222", "123456") is SignFetchResult.Ok)
        assertEquals(3, server.requests.size)
        assertTrue(server.requests[2].url.toString().startsWith("https://mobilelearn.chaoxing.com/newsign/preSign?"))

        // 迟到宽限期保护：预签文本回「不在签到时间」也不提前掐死，交给 submitSign 真实回包裁定
        server.enqueue(body = nativeSessionReply())
        server.enqueue(body = "不在签到时间")
        assertTrue(newClient(server).preSign("c", "1001", "111", "222", "123456") is SignFetchResult.Ok)
    }

    @Test
    fun `preSign stops on need login rate limit and network failure`(): Unit = runBlocking {
        val s1 = FakeServer()
        s1.enqueue(code = 500) // userLogin4Uname 失败不阻断后续预签
        s1.enqueue(code = 401)
        assertTrue(newClient(s1).preSign("c", "1", "11", "22", "123456") is SignFetchResult.NeedLogin)

        val s2 = FakeServer()
        s2.enqueue(code = 500)
        s2.enqueue(code = 302, location = "https://passport2.chaoxing.com/login")
        assertTrue(newClient(s2).preSign("c", "1", "11", "22", "123456") is SignFetchResult.NeedLogin)

        val s3 = FakeServer()
        s3.enqueue(code = 500)
        s3.enqueue(body = "<html><head><title>用户登录</title></head></html>")
        assertTrue(newClient(s3).preSign("c", "1", "11", "22", "123456") is SignFetchResult.NeedLogin)

        val s4 = FakeServer()
        s4.enqueue(code = 500)
        s4.enqueue(body = "请先登录")
        assertTrue(newClient(s4).preSign("c", "1", "11", "22", "123456") is SignFetchResult.NeedLogin)

        val s5 = FakeServer()
        s5.enqueue(code = 500)
        s5.enqueue(body = "您已被限制访问")
        assertTrue(newClient(s5).preSign("c", "1", "11", "22", "123456") is SignFetchResult.RateLimited)

        val s6 = FakeServer()
        s6.enqueue(body = "{\"result\":0}")
        s6.enqueue(throwIo = "timeout")
        s6.enqueue(throwIo = "timeout")
        assertTrue(newClient(s6).preSign("c", "1", "11", "22", "123456") is SignFetchResult.NetworkError)
    }

    @Test
    fun `preSign invalid input rejected without requests`(): Unit = runBlocking {
        val server = FakeServer()
        assertTrue(newClient(server).preSign("", "1", "11", "22", "123456") is SignFetchResult.NeedLogin)
        assertTrue(newClient(server).preSign("c", "1", "11", "22", "abc") is SignFetchResult.Rejected)
        assertTrue(server.requests.isEmpty())
    }

    // ───────────────────────── 反作弊上报链 ─────────────────────────

    @Test
    fun `runAntiCheat reports analysis code to analysis2`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(body = "var code = '+'a7398026df72b36c8b10bc15787d34a1'; done()")
        server.enqueue(body = "success")
        val ok = newClient(server).runAntiCheat("c", "1001", "123456") as SignFetchResult.Ok<String>
        assertTrue(ok.data.contains("code 已上报"))
        assertEquals(2, server.requests.size)
        assertTrue(server.requests[0].url.toString().contains("/pptSign/analysis?vs=1&DB_STRATEGY=RANDOM&aid=123456"))
        assertTrue(
            server.requests[1].url.toString()
                .contains("/pptSign/analysis2?DB_STRATEGY=RANDOM&code=a7398026df72b36c8b10bc15787d34a1"),
        )
    }

    @Test
    fun `runAntiCheat skips non blocking failures but stops on login and rate limit`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(body = "no code here")
        val noCode = newClient(server).runAntiCheat("c", "1001", "123456") as SignFetchResult.Ok<String>
        assertTrue(noCode.data.contains("没有 code"))
        assertEquals(1, server.requests.size)

        server.enqueue(throwIo = "reset")
        val io = newClient(server).runAntiCheat("c", "1001", "123456") as SignFetchResult.Ok<String>
        assertTrue(io.data.contains("analysis 没跑到"))
        assertEquals(2, server.requests.size) // 不重试

        server.enqueue(code = 302, location = "https://passport2.chaoxing.com/login")
        assertTrue(newClient(server).runAntiCheat("c", "1001", "123456") is SignFetchResult.NeedLogin)
        assertEquals(3, server.requests.size)

        server.enqueue(body = "var code = '+'a7398026df72b36c8b10bc15787d34a1';")
        server.enqueue(body = "您已被限制访问")
        assertTrue(newClient(server).runAntiCheat("c", "1001", "123456") is SignFetchResult.RateLimited)
        assertEquals(5, server.requests.size)

        server.enqueue(body = "var code = '+'a7398026df72b36c8b10bc15787d34a1';")
        server.enqueue(code = 500)
        val skip = newClient(server).runAntiCheat("c", "1001", "123456") as SignFetchResult.Ok<String>
        assertTrue(skip.data.contains("analysis2 没跑到"))
        assertEquals(7, server.requests.size)
    }

    // ───────────────────────── 签到提交 ─────────────────────────

    private suspend fun submit(
        client: XuexitongSignClient,
        kind: SignKind = SignKind.LOCATION_SUBMIT,
        activeId: String = "123456",
        courseId: String = "111",
        classId: String = "222",
        address: String = "测试地址",
        latitude: String = "30.500000",
        longitude: String = "114.300000",
        fid: String = "900",
        name: String = "",
    ): SignFetchResult<SignReply> = client.submitSign(
        cookies = "_uid=1001; fid=900",
        uid = "1001",
        fid = fid,
        courseId = courseId,
        classId = classId,
        activeId = activeId,
        kind = kind,
        address = address,
        latitude = latitude,
        longitude = longitude,
        name = name,
    )

    @Test
    fun `submitSign location submit posts signed native form with refreshed session`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(
            body = nativeSessionReply(name = "董芝光", cid = "cid-test-1", sc = "sc-test-1"),
            setCookies = listOf("vc3=bound_vc3; Path=/; Domain=.chaoxing.com"),
        )
        server.enqueue(body = "success")
        val client = newClient(server)
        val ok = submit(client, latitude = "34.823293", longitude = "113.542222") as SignFetchResult.Ok<SignReply>
        assertTrue(ok.data.ok)
        assertEquals("success", ok.data.serverText)
        assertEquals(2, server.requests.size)
        assertEquals(XuexitongSignRules.URL_USER_LOGIN_4U, server.requests[0].url.toString())

        val req = server.requests[1]
        assertEquals("POST", req.method)
        assertEquals("https://mobilelearn.chaoxing.com/pptSign/stuSignajax", req.url.toString())
        assertTrue(req.header("User-Agent").orEmpty().startsWith("Dalvik/"))
        assertTrue(req.header("User-Agent").orEmpty().contains("(schild:"))
        assertEquals(XuexitongSignRules.locationSignReferer("123456"), req.header("Referer"))
        assertTrue(req.header("Cookie").orEmpty().contains("vc3=bound_vc3"))
        assertTrue(req.header("Cookie").orEmpty().contains("_uid=1001"))

        val f = formMap(req)
        assertEquals("董芝光", f["name"])
        assertEquals("测试地址", f["address"])
        assertEquals("123456", f["activeId"])
        assertEquals("111", f["courseId"])
        assertEquals("1001", f["uid"])
        assertEquals("", f["clientip"])
        assertEquals("34.823293", f["latitude"])
        assertEquals("113.542222", f["longitude"])
        assertEquals("0", f["fid"])
        assertEquals("15", f["appType"])
        assertEquals("1", f["ifTiJiao"])
        assertEquals("-1", f["vpProbability"])
        assertEquals("0", f["ifCFP"])
        assertTrue(!f["deviceCode"].isNullOrBlank())

        val locStr = f["locationResult"].orEmpty()
        val locJson = kotlinx.serialization.json.Json.parseToJsonElement(locStr) as kotlinx.serialization.json.JsonObject
        val signCfg = locJson["signConfig"] as kotlinx.serialization.json.JsonObject
        val cxtime = signCfg["cxtime"]!!.toString().trim('"')
        val expectedLoc = XuexitongSignRules.buildLocationResult(
            "cid-test-1", cxtime, "34.823293", "113.542222", "测试地址", "sc-test-1",
        )
        assertEquals(expectedLoc, locStr)
    }

    @Test
    fun `submitSign location submit maps server ended and locationAuth error without fake success`(): Unit = runBlocking {
        // 预签缓存原生会话后，submitSign 直接复用（不再重复 userLogin4Uname）
        val server = FakeServer()
        server.enqueue(body = nativeSessionReply(), setCookies = listOf("vc3=v2; Path=/"))
        server.enqueue(body = "<html><title>签到</title></html>")
        val client = newClient(server)
        assertTrue(client.preSign("_uid=1001; fid=900", "1001", "111", "222", "123456") is SignFetchResult.Ok)
        assertEquals(2, server.requests.size)

        server.enqueue(body = "签到已结束")
        val ended = submit(client)
        assertTrue(ended is SignFetchResult.Ended)
        assertEquals(3, server.requests.size) // 复用缓存，未再调 userLogin4Uname

        server.enqueue(body = "success2")
        assertTrue(submit(client) is SignFetchResult.Ended)
        assertEquals(4, server.requests.size)

        server.enqueue(body = "locationAuthError_LCR004")
        val authErr = submit(client)
        assertTrue(authErr is SignFetchResult.Rejected)
        assertTrue((authErr as SignFetchResult.Rejected).message.contains("位置防伪鉴权未通过"))
        assertEquals(5, server.requests.size)

        // 未做预签直接提交，但设备参数接口失败时不盲发提交请求
        val sFail = FakeServer()
        sFail.enqueue(code = 500)
        sFail.enqueue(code = 500)
        val failed = submit(newClient(sFail))
        assertTrue(failed is SignFetchResult.ParseFailed)
        assertEquals(1, sFail.requests.size) // userLogin4Uname HTTP 500 未打 stuSignajax，直接安全中止
    }

    @Test
    fun `submitSign no submit omits coordinates and clientip is present`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(body = "success")
        val client = newClient(server)
        val ok = submit(client, kind = SignKind.LOCATION_NO_SUBMIT, address = "X", latitude = "30", longitude = "114")
            as SignFetchResult.Ok<SignReply>
        assertTrue(ok.data.ok)
        val url = server.requests[0].url.toString()
        assertTrue(url.contains("&clientip="))
        assertFalse(url.contains("latitude="))
        assertFalse(url.contains("longitude="))
        assertFalse(url.contains("address="))
        assertFalse(url.contains("fid="))
        assertFalse(url.contains("appType="))
    }

    @Test
    fun `submitSign rejects invalid input without sending request`(): Unit = runBlocking {
        val server = FakeServer()
        val client = newClient(server)
        assertTrue(submit(client, kind = SignKind.QRCODE) is SignFetchResult.Rejected)
        assertTrue(submit(client, activeId = "abc") is SignFetchResult.Rejected)
        assertTrue(submit(client, latitude = "") is SignFetchResult.Rejected)
        assertTrue(submit(client, fid = "") is SignFetchResult.Rejected)
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun `submitSign waf html with chinese name retries once without name`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(body = "<html><head><title>安全验证</title></head><body>验证</body></html>")
        server.enqueue(body = "签到成功")
        val client = newClient(server)
        val ok = submit(client, kind = SignKind.LOCATION_NO_SUBMIT, name = "张三") as SignFetchResult.Ok<SignReply>
        assertTrue(ok.data.ok)
        assertEquals(2, server.requests.size)
        assertTrue(server.requests[0].url.toString().contains("name=%E5%BC%A0%E4%B8%89"))
        assertFalse(server.requests[1].url.toString().contains("name="))
        assertTrue(server.requests[1].url.toString().contains("activeId=123456"))
    }

    @Test
    fun `submitSign html outcomes map to parse failed or need login`(): Unit = runBlocking {
        val server = FakeServer()
        val client = newClient(server)
        // 去 name 重试后仍是 WAF HTML → ParseFailed，只重试一次
        server.enqueue(body = "<html><head><title>安全验证</title></head></html>")
        server.enqueue(body = "<html><head><title>安全验证</title></head></html>")
        assertTrue(submit(client, kind = SignKind.LOCATION_NO_SUBMIT, name = "张三") is SignFetchResult.ParseFailed)
        assertEquals(2, server.requests.size)

        // 无 name 时登录页 HTML → NeedLogin
        server.enqueue(body = "<html><head><title>用户登录</title></head></html>")
        assertTrue(submit(client, kind = SignKind.LOCATION_NO_SUBMIT, name = "") is SignFetchResult.NeedLogin)
        assertEquals(3, server.requests.size)

        // 第一次是登录页 HTML，去 name 重试后成功 → Ok
        server.enqueue(body = "<html><head><title>用户登录</title></head></html>")
        server.enqueue(body = "success")
        assertTrue(submit(client, kind = SignKind.LOCATION_NO_SUBMIT, name = "张三") is SignFetchResult.Ok)
        assertEquals(5, server.requests.size)
    }

    @Test
    fun `submitSign classifies logged out rate limit redirects http errors and timeout`(): Unit = runBlocking {
        val server = FakeServer()
        val client = newClient(server)

        server.enqueue(body = "请先登录")
        assertTrue(submit(client, kind = SignKind.LOCATION_NO_SUBMIT) is SignFetchResult.NeedLogin)

        server.enqueue(body = "您已被限制访问")
        assertTrue(submit(client, kind = SignKind.LOCATION_NO_SUBMIT) is SignFetchResult.RateLimited)

        server.enqueue(code = 302, location = "https://passport2.chaoxing.com/login")
        assertTrue(submit(client, kind = SignKind.LOCATION_NO_SUBMIT) is SignFetchResult.NeedLogin)

        server.enqueue(code = 302, location = "https://example.com/other")
        val redir = submit(client, kind = SignKind.LOCATION_NO_SUBMIT) as SignFetchResult.NetworkError
        assertTrue(redir.message.contains("重定向"))

        server.enqueue(code = 403)
        assertTrue(submit(client, kind = SignKind.LOCATION_NO_SUBMIT) is SignFetchResult.NeedLogin)

        val before = server.requests.size
        server.enqueue(throwIo = "timeout")
        val timeout = submit(client, kind = SignKind.LOCATION_NO_SUBMIT) as SignFetchResult.NetworkError
        assertTrue(timeout.message.contains("timeout"))
        assertEquals(1, server.requests.size - before) // sign 超时不重试
    }
}