package com.palmzzu.app.data.xuexitong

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
    )

    private class FakeServer : Interceptor {
        val requests = mutableListOf<Request>()
        private val queue = ArrayDeque<FakeResponse>()
        fun enqueue(
            code: Int = 200,
            body: String = "",
            location: String? = null,
            throwIo: String? = null,
        ) {
            queue.addLast(FakeResponse(code, body, location, throwIo))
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
            return b.build()
        }
    }

    private fun newClient(server: FakeServer, submitDelayMs: Long = 0L): XuexitongSignClient {
        val ok = OkHttpClient.Builder()
            .addInterceptor(server)
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        return XuexitongSignClient(ok, submitDelayMs = submitDelayMs)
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

    // ───────────────────────── 预签到 ─────────────────────────

    @Test
    fun `preSign pc success html is ok and stops on ended or rate limit`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(body = "<html><head><title>签到</title></head><body>ok</body></html>")
        val ok = newClient(server).preSign("c", "1001", "111", "222", "123456") as SignFetchResult.Ok<String>
        assertTrue(ok.data.contains("<html"))
        assertEquals(1, server.requests.size)
        assertEquals(
            "https://mobilelearn.chaoxing.com/widget/sign/pcStuSignController/preSign?activeId=123456",
            server.requests[0].url.toString(),
        )

        server.enqueue(body = "活动已结束")
        assertTrue(newClient(server).preSign("c", "1001", "111", "222", "123456") is SignFetchResult.Ended)
        assertEquals(2, server.requests.size)

        server.enqueue(body = "您已被限制访问")
        assertTrue(newClient(server).preSign("c", "1001", "111", "222", "123456") is SignFetchResult.RateLimited)
        assertEquals(3, server.requests.size)
    }

    @Test
    fun `preSign pc login redirect is need login without legacy fallback`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(code = 302, location = "https://passport2.chaoxing.com/login")
        assertTrue(newClient(server).preSign("c", "1", "11", "22", "123456") is SignFetchResult.NeedLogin)
        assertEquals(1, server.requests.size)

        server.enqueue(code = 403)
        assertTrue(newClient(server).preSign("c", "1", "11", "22", "123456") is SignFetchResult.NeedLogin)
        assertEquals(2, server.requests.size)
    }

    @Test
    fun `preSign pc failure falls back to legacy preSign and maps legacy replies`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(code = 500)
        server.enqueue(body = "success")
        val ok = newClient(server).preSign("c", "1001", "111", "222", "123456") as SignFetchResult.Ok<String>
        assertEquals("success", ok.data)
        assertEquals(2, server.requests.size)
        val legacyUrl = server.requests[1].url.toString()
        assertTrue(legacyUrl.startsWith("https://mobilelearn.chaoxing.com/newsign/preSign?"))
        assertTrue(legacyUrl.contains("courseId=111&classId=222&activePrimaryId=123456"))
        assertTrue(legacyUrl.contains("uid=1001&ut=s"))

        // 网络异常也兜底旧入口
        val s2 = FakeServer()
        s2.enqueue(throwIo = "timeout")
        s2.enqueue(body = "1")
        assertTrue(newClient(s2).preSign("c", "1", "11", "22", "123456") is SignFetchResult.Ok)
        assertEquals(2, s2.requests.size)

        // 旧入口未登录短文本 / HTML 登录页 / WAF HTML / 已结束
        server.enqueue(code = 500)
        server.enqueue(body = "请先登录")
        assertTrue(newClient(server).preSign("c", "1", "11", "22", "123456") is SignFetchResult.NeedLogin)

        server.enqueue(code = 500)
        server.enqueue(body = "<html><head><title>用户登录</title></head></html>")
        assertTrue(newClient(server).preSign("c", "1", "11", "22", "123456") is SignFetchResult.NeedLogin)

        server.enqueue(code = 500)
        server.enqueue(body = "<html><head><title>安全验证</title></head></html>")
        assertTrue(newClient(server).preSign("c", "1", "11", "22", "123456") is SignFetchResult.ParseFailed)

        server.enqueue(code = 500)
        server.enqueue(body = "不在签到时间")
        assertTrue(newClient(server).preSign("c", "1", "11", "22", "123456") is SignFetchResult.Ended)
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
    fun `submitSign location submit sends expected params once`(): Unit = runBlocking {
        val server = FakeServer()
        server.enqueue(body = "success")
        val client = newClient(server)
        val ok = submit(client) as SignFetchResult.Ok<SignReply>
        assertTrue(ok.data.ok)
        assertEquals("success", ok.data.serverText)
        assertEquals(1, server.requests.size)
        val req = server.requests[0]
        val url = req.url.toString()
        assertTrue(url.startsWith("https://mobilelearn.chaoxing.com/pptSign/stuSignajax?"))
        assertTrue(url.contains("activeId=123456"))
        assertTrue(url.contains("uid=1001"))
        assertTrue(url.contains("courseId=111"))
        assertTrue(url.contains("classId=222"))
        assertTrue(url.contains("address=%E6%B5%8B%E8%AF%95%E5%9C%B0%E5%9D%80"))
        assertTrue(url.contains("latitude=30.500000"))
        assertTrue(url.contains("longitude=114.300000"))
        assertTrue(url.contains("fid=900"))
        assertTrue(url.contains("appType=15&ifTiJiao=1"))
        assertFalse(url.contains("clientip="))
        assertEquals(XuexitongSignRules.NATIVE_UA, req.header("User-Agent"))
        assertEquals("https://mobilelearn.chaoxing.com/", req.header("Referer"))
        assertEquals("_uid=1001; fid=900", req.header("Cookie"))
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
        val ok = submit(client, name = "张三") as SignFetchResult.Ok<SignReply>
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
        assertTrue(submit(client, name = "张三") is SignFetchResult.ParseFailed)
        assertEquals(2, server.requests.size)

        // 无 name 时登录页 HTML → NeedLogin
        server.enqueue(body = "<html><head><title>用户登录</title></head></html>")
        assertTrue(submit(client, name = "") is SignFetchResult.NeedLogin)
        assertEquals(3, server.requests.size)

        // 第一次是登录页 HTML，去 name 重试后成功 → Ok
        server.enqueue(body = "<html><head><title>用户登录</title></head></html>")
        server.enqueue(body = "success")
        assertTrue(submit(client, name = "张三") is SignFetchResult.Ok)
        assertEquals(5, server.requests.size)
    }

    @Test
    fun `submitSign classifies logged out rate limit redirects http errors and timeout`(): Unit = runBlocking {
        val server = FakeServer()
        val client = newClient(server)

        server.enqueue(body = "请先登录")
        assertTrue(submit(client) is SignFetchResult.NeedLogin)

        server.enqueue(body = "您已被限制访问")
        assertTrue(submit(client) is SignFetchResult.RateLimited)

        server.enqueue(code = 302, location = "https://passport2.chaoxing.com/login")
        assertTrue(submit(client) is SignFetchResult.NeedLogin)

        server.enqueue(code = 302, location = "https://example.com/other")
        val redir = submit(client) as SignFetchResult.NetworkError
        assertTrue(redir.message.contains("重定向"))

        server.enqueue(code = 403)
        assertTrue(submit(client) is SignFetchResult.NeedLogin)

        val before = server.requests.size
        server.enqueue(throwIo = "timeout")
        val timeout = submit(client) as SignFetchResult.NetworkError
        assertTrue(timeout.message.contains("timeout"))
        assertEquals(1, server.requests.size - before) // sign 超时不重试
    }
}