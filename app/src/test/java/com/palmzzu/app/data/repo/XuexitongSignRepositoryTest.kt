package com.palmzzu.app.data.repo

import com.palmzzu.app.data.xuexitong.XuexitongSessionSource
import com.palmzzu.app.data.xuexitong.XuexitongSignGateway
import com.palmzzu.app.domain.xuexitong.LocationSignRequest
import com.palmzzu.app.domain.xuexitong.SignActiveInfo
import com.palmzzu.app.domain.xuexitong.SignActivity
import com.palmzzu.app.domain.xuexitong.SignCourse
import com.palmzzu.app.domain.xuexitong.SignFetchResult
import com.palmzzu.app.domain.xuexitong.SignFlowResult
import com.palmzzu.app.domain.xuexitong.SignKind
import com.palmzzu.app.domain.xuexitong.SignReply
import com.palmzzu.app.domain.xuexitong.SignSessionState
import com.palmzzu.app.domain.xuexitong.SignStopReason
import com.palmzzu.app.domain.xuexitong.SignVerdict
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 定位签到仓库：假网关 + 假会话，钉住零请求门控、防连点、流程顺序、抖动与两路对照。 */
class XuexitongSignRepositoryTest {

    private class FakeSession(
        var cookie: String? = "_uid=1001; fid=900; uf=abc",
        var has: Boolean = true,
        var expired: Boolean = false,
        var sig: String? = "sig-1",
    ) : XuexitongSessionSource {
        val markExpiredCalls = mutableListOf<Boolean>()
        override fun current(): String? = cookie
        override fun hasSession(): Boolean = has
        override fun capturedAt(): Long = 0L
        override fun isExpired(): Boolean = expired
        override fun markExpired(value: Boolean) {
            expired = value
            markExpiredCalls += value
        }
        override fun signature(): String? = sig
        override fun clear() {
            cookie = null
            has = false
        }
    }

    private data class SignCall(
        val cookies: String,
        val uid: String,
        val fid: String,
        val courseId: String,
        val classId: String,
        val activeId: String,
        val kind: SignKind,
        val address: String,
        val latitude: String,
        val longitude: String,
        val name: String,
    )

    private class FakeClient : XuexitongSignGateway {
        var coursesResult: SignFetchResult<List<SignCourse>> = SignFetchResult.Ok(emptyList())
        var activeInfoResult: SignFetchResult<SignActiveInfo> = SignFetchResult.Ok(SignActiveInfo())
        var activeListResult: SignFetchResult<List<SignActivity>> = SignFetchResult.Ok(emptyList())
        var preSignResult: SignFetchResult<String> = SignFetchResult.Ok("ok")
        var antiCheatResult: SignFetchResult<String> = SignFetchResult.Ok("code 已上报")
        var signResult: SignFetchResult<SignReply> = SignFetchResult.Ok(SignReply(true, "success"))
        var preSignGate: CompletableDeferred<Unit>? = null

        var coursesCalls = 0
        var activeInfoCalls = 0
        var activeListCalls = 0
        var preSignCalls = 0
        var antiCheatCalls = 0
        var signCalls = 0
        val signCallsLog = mutableListOf<SignCall>()
        val activeListArgs = mutableListOf<Pair<String, String>>()
        val preSignArgs = mutableListOf<Triple<String, String, String>>()

        override suspend fun fetchCourses(cookies: String): SignFetchResult<List<SignCourse>> {
            coursesCalls++
            return coursesResult
        }

        override suspend fun fetchActiveInfo(cookies: String, activeId: String): SignFetchResult<SignActiveInfo> {
            activeInfoCalls++
            return activeInfoResult
        }

        override suspend fun fetchActiveList(
            cookies: String,
            courseId: String,
            classId: String,
        ): SignFetchResult<List<SignActivity>> {
            activeListCalls++
            activeListArgs += courseId to classId
            return activeListResult
        }

        override suspend fun preSign(
            cookies: String,
            uid: String,
            courseId: String,
            classId: String,
            activeId: String,
        ): SignFetchResult<String> {
            preSignCalls++
            preSignArgs += Triple(courseId, classId, activeId)
            preSignGate?.await()
            return preSignResult
        }

        override suspend fun runAntiCheat(
            cookies: String,
            uid: String,
            activeId: String,
        ): SignFetchResult<String> {
            antiCheatCalls++
            return antiCheatResult
        }

        override suspend fun submitSign(
            cookies: String,
            uid: String,
            fid: String,
            courseId: String,
            classId: String,
            activeId: String,
            kind: SignKind,
            address: String,
            latitude: String,
            longitude: String,
            name: String,
        ): SignFetchResult<SignReply> {
            signCalls++
            signCallsLog += SignCall(cookies, uid, fid, courseId, classId, activeId, kind, address, latitude, longitude, name)
            return signResult
        }
    }

    private fun repo(
        client: FakeClient,
        session: FakeSession,
        jitter: (Double, Double) -> Pair<String, String> = { _, _ -> "30.500100" to "114.300100" },
    ) = XuexitongSignRepository(client = client, session = session, jitterShift = jitter)

    private fun request(
        activeId: String = "https://x.test/sign?activeId=123456",
        courseId: String = "111",
        classId: String = "222",
        kind: SignKind = SignKind.LOCATION_SUBMIT,
        address: String = " 测试地址 ",
        latitude: String = "30.5",
        longitude: String = "114.3",
        jitter: Boolean = true,
        statusBefore: String = "待签到",
    ) = LocationSignRequest(
        activeId = activeId,
        courseId = courseId,
        classId = classId,
        kind = kind,
        address = address,
        latitude = latitude,
        longitude = longitude,
        jitter = jitter,
        statusBefore = statusBefore,
    )

    @Test
    fun `session state maps not connected expired incomplete ready and reload`() {
        val client = FakeClient()
        val session = FakeSession(has = false, cookie = null)
        val repo = repo(client, session)
        assertEquals(SignSessionState.NOT_CONNECTED, repo.sessionState.value)

        session.has = true
        session.cookie = "_uid=1001; fid=900"
        repo.reload()
        assertEquals(SignSessionState.READY, repo.sessionState.value)
        assertEquals("sig-1", repo.sessionSignature())

        session.cookie = "_uid=1001; uf=abc"
        repo.reload()
        assertEquals(SignSessionState.INCOMPLETE, repo.sessionState.value)

        session.cookie = "_uid=1001; fid=900"
        session.expired = true
        repo.reload()
        assertEquals(SignSessionState.EXPIRED, repo.sessionState.value)
    }

    @Test
    fun `not ready session sends zero requests for all operations`(): Unit = runTest {
        val client = FakeClient()
        val session = FakeSession(has = false, cookie = null)
        val repo = repo(client, session)

        assertTrue(repo.fetchCourses() is SignFetchResult.NeedLogin)
        assertTrue(repo.fetchActiveInfo("123456") is SignFetchResult.NeedLogin)
        assertTrue(repo.fetchActiveList("11", "22") is SignFetchResult.NeedLogin)
        val flow = repo.submitLocationSign(request())
        assertTrue(flow is SignFlowResult.Stopped && flow.reason == SignStopReason.NOT_READY)
        assertTrue((flow as SignFlowResult.Stopped).message.contains("还没连接"))
        assertEquals(0, client.coursesCalls + client.activeInfoCalls + client.activeListCalls +
            client.preSignCalls + client.antiCheatCalls + client.signCalls)
        assertTrue(session.markExpiredCalls.isEmpty())
        assertFalse(repo.submitting.value)

        // 缺 fid：同样零请求，提示缺字段
        session.has = true
        session.cookie = "_uid=1001; uf=abc"
        repo.reload()
        val missing = repo.submitLocationSign(request()) as SignFlowResult.Stopped
        assertEquals(SignStopReason.NOT_READY, missing.reason)
        assertTrue(missing.message.contains("缺少签到所需字段"))
        assertEquals(0, client.preSignCalls)
        assertTrue(session.markExpiredCalls.isEmpty())
    }

    @Test
    fun `read only calls delegate and mark expired on need login`(): Unit = runTest {
        val client = FakeClient()
        val session = FakeSession()
        val repo = repo(client, session)

        val courses = listOf(SignCourse("11", "22", "高数", "张"))
        client.coursesResult = SignFetchResult.Ok(courses)
        assertEquals(courses, (repo.fetchCourses() as SignFetchResult.Ok<List<SignCourse>>).data)

        client.activeInfoResult = SignFetchResult.Ok(SignActiveInfo(otherId = "4"))
        assertEquals("4", (repo.fetchActiveInfo("123456") as SignFetchResult.Ok<SignActiveInfo>).data.otherId)

        client.activeListResult = SignFetchResult.Ok(listOf(SignActivity(id = "123456", status = "待签到")))
        assertEquals(1, (repo.fetchActiveList("11", "22") as SignFetchResult.Ok<List<SignActivity>>).data.size)
        assertEquals(listOf("11" to "22"), client.activeListArgs)
        assertFalse(session.expired)

        client.coursesResult = SignFetchResult.NeedLogin("请重新登录")
        assertTrue(repo.fetchCourses() is SignFetchResult.NeedLogin)
        assertTrue(session.expired)
        assertEquals(listOf(true), session.markExpiredCalls)
        assertEquals(SignSessionState.EXPIRED, repo.sessionState.value)
    }

    @Test
    fun `happy path applies jitter runs workflow in order and confirms verdict`(): Unit = runTest {
        val client = FakeClient()
        val session = FakeSession()
        var jitterCalls = 0
        val repo = repo(client, session) { lat, lon ->
            jitterCalls++
            assertEquals(30.5, lat, 1e-9)
            assertEquals(114.3, lon, 1e-9)
            "30.500100" to "114.300100"
        }
        client.activeListResult = SignFetchResult.Ok(listOf(SignActivity(id = "123456", status = "已签到")))

        val result = repo.submitLocationSign(request()) as SignFlowResult.Finished
        assertEquals(SignVerdict.CONFIRMED, result.verdict)
        assertEquals(SignKind.LOCATION_SUBMIT, result.kind)
        assertEquals("123456", result.activeId)
        assertTrue(result.note.contains("已确认签上"))
        assertEquals("已签到", result.statusAfter)
        assertEquals("待签到", result.statusBefore)
        assertTrue(result.replyOk)
        assertEquals(1, jitterCalls)

        assertEquals(1, client.preSignCalls)
        assertEquals(1, client.antiCheatCalls)
        assertEquals(1, client.signCalls)
        assertEquals(1, client.activeListCalls)
        assertEquals(listOf("111" to "222"), client.activeListArgs)
        assertEquals(Triple("111", "222", "123456"), client.preSignArgs[0])

        val call = client.signCallsLog[0]
        assertEquals("_uid=1001; fid=900; uf=abc", call.cookies)
        assertEquals("1001", call.uid)
        assertEquals("900", call.fid)
        assertEquals("111", call.courseId)
        assertEquals("222", call.classId)
        assertEquals("123456", call.activeId)
        assertEquals(SignKind.LOCATION_SUBMIT, call.kind)
        assertEquals("测试地址", call.address)
        assertEquals("30.500100", call.latitude)
        assertEquals("114.300100", call.longitude)
        assertFalse(repo.submitting.value)
        assertFalse(session.expired)
    }

    @Test
    fun `jitter off keeps original coordinates and no submit kind clears coords`(): Unit = runTest {
        val client = FakeClient()
        client.activeListResult = SignFetchResult.Ok(listOf(SignActivity(id = "123456", status = "已签到")))
        var jitterCalls = 0
        val repo = repo(client, FakeSession()) { _, _ ->
            jitterCalls++
            "1.0" to "2.0"
        }

        repo.submitLocationSign(request(jitter = false))
        assertEquals(0, jitterCalls)
        assertEquals("30.5", client.signCallsLog[0].latitude)
        assertEquals("114.3", client.signCallsLog[0].longitude)
        assertEquals("测试地址", client.signCallsLog[0].address)

        val noSubmit = repo.submitLocationSign(
            request(kind = SignKind.LOCATION_NO_SUBMIT, address = "X", latitude = "30.5", longitude = "114.3", jitter = true),
        )
        assertTrue(noSubmit is SignFlowResult.Finished)
        assertEquals(0, jitterCalls)
        val call = client.signCallsLog[1]
        assertEquals(SignKind.LOCATION_NO_SUBMIT, call.kind)
        assertEquals("", call.address)
        assertEquals("", call.latitude)
        assertEquals("", call.longitude)
    }

    @Test
    fun `unconfirmed when reply ok but list not signed or verify fails`(): Unit = runTest {
        val client = FakeClient()
        val session = FakeSession()
        val repo = repo(client, session)
        client.signResult = SignFetchResult.Ok(SignReply(true, "success"))
        client.activeListResult = SignFetchResult.Ok(listOf(SignActivity(id = "123456", status = "待签到")))
        val notSigned = repo.submitLocationSign(request()) as SignFlowResult.Finished
        assertEquals(SignVerdict.UNCONFIRMED, notSigned.verdict)
        assertTrue(notSigned.note.contains("不算签上"))
        assertFalse(com.palmzzu.app.domain.xuexitong.XuexitongSignRules.counts(notSigned.verdict))

        // 列表查不到（没这条活动）→ UNCONFIRMED
        client.activeListResult = SignFetchResult.Ok(emptyList())
        val missingRow = repo.submitLocationSign(request()) as SignFlowResult.Finished
        assertEquals(SignVerdict.UNCONFIRMED, missingRow.verdict)
        assertEquals("", missingRow.statusAfter)

        // 验证列表网络失败 → 保守 UNCONFIRMED，不宣称成功
        client.activeListResult = SignFetchResult.NetworkError("网络异常（timeout）")
        val net = repo.submitLocationSign(request()) as SignFlowResult.Finished
        assertEquals(SignVerdict.UNCONFIRMED, net.verdict)
        assertEquals("", net.statusAfter)

        // 验证列表需要重登 → 标记过期，仍按两路对照给 UNCONFIRMED
        client.activeListResult = SignFetchResult.NeedLogin("重新登录")
        val relogin = repo.submitLocationSign(request()) as SignFlowResult.Finished
        assertEquals(SignVerdict.UNCONFIRMED, relogin.verdict)
        assertTrue(session.expired)
        assertEquals(SignSessionState.EXPIRED, repo.sessionState.value)
    }

    @Test
    fun `already and failed verdicts come from reply and list`(): Unit = runTest {
        val client = FakeClient()
        val repo = repo(client, FakeSession())

        client.signResult = SignFetchResult.Ok(SignReply(false, "您已签到过了"))
        client.activeListResult = SignFetchResult.Ok(emptyList())
        val already = repo.submitLocationSign(request()) as SignFlowResult.Finished
        assertEquals(SignVerdict.ALREADY, already.verdict)
        assertTrue(already.note.contains("之前就签过"))

        client.signResult = SignFetchResult.Ok(SignReply(false, "参数错误"))
        client.activeListResult = SignFetchResult.Ok(listOf(SignActivity(id = "123456", status = "待签到")))
        val failed = repo.submitLocationSign(request()) as SignFlowResult.Finished
        assertEquals(SignVerdict.FAILED, failed.verdict)
        assertTrue(failed.note.contains("参数错误"))
    }

    @Test
    fun `preSign stops flow on ended rate limit need login network and rejected`(): Unit = runTest {
        val client = FakeClient()
        val session = FakeSession()
        val repo = repo(client, session)

        client.preSignResult = SignFetchResult.Ended("活动已结束")
        val ended = repo.submitLocationSign(request()) as SignFlowResult.Stopped
        assertEquals(SignStopReason.ENDED, ended.reason)
        assertEquals(0, client.signCalls)
        assertEquals(0, client.antiCheatCalls)
        assertEquals(0, client.activeListCalls)

        client.preSignResult = SignFetchResult.RateLimited("限流")
        val rate = repo.submitLocationSign(request()) as SignFlowResult.Stopped
        assertEquals(SignStopReason.RATE_LIMITED, rate.reason)
        assertEquals(0, client.signCalls)

        client.preSignResult = SignFetchResult.NeedLogin("要重登")
        val login = repo.submitLocationSign(request()) as SignFlowResult.Stopped
        assertEquals(SignStopReason.NEED_LOGIN, login.reason)
        assertEquals(0, client.signCalls)
        assertTrue(session.expired)
        assertEquals(SignSessionState.EXPIRED, repo.sessionState.value)

        val session2 = FakeSession()
        val repo2 = repo(FakeClient(), session2)
        val c2 = FakeClient()
        c2.preSignResult = SignFetchResult.NetworkError("网络异常（timeout）")
        val net = repo(c2, session2).submitLocationSign(request()) as SignFlowResult.Stopped
        assertEquals(SignStopReason.NETWORK, net.reason)
        assertTrue(net.message.contains("预签到没通过"))
        assertEquals(0, c2.signCalls)

        val c3 = FakeClient()
        c3.preSignResult = SignFetchResult.Rejected("活动 ID 不对")
        assertTrue(repo(c3, session2).submitLocationSign(request()) is SignFlowResult.Rejected)
        assertEquals(0, c3.signCalls)
    }

    @Test
    fun `anti cheat need login and rate limit stop before sign`(): Unit = runTest {
        val client = FakeClient()
        val session = FakeSession()
        val repo = repo(client, session)

        client.antiCheatResult = SignFetchResult.NeedLogin("要重登")
        val login = repo.submitLocationSign(request()) as SignFlowResult.Stopped
        assertEquals(SignStopReason.NEED_LOGIN, login.reason)
        assertEquals(0, client.signCalls)
        assertTrue(session.expired)

        val session2 = FakeSession()
        val client2 = FakeClient()
        val repo2 = repo(client2, session2)
        client2.antiCheatResult = SignFetchResult.RateLimited("限流")
        val rate = repo2.submitLocationSign(request()) as SignFlowResult.Stopped
        assertEquals(SignStopReason.RATE_LIMITED, rate.reason)
        assertEquals(0, client2.signCalls)
        assertFalse(session2.expired)
    }

    @Test
    fun `sign failures map to stopped reasons without extra sign calls`(): Unit = runTest {
        val client = FakeClient()
        val session = FakeSession()
        val repo = repo(client, session)

        client.signResult = SignFetchResult.NeedLogin("要重登")
        val login = repo.submitLocationSign(request()) as SignFlowResult.Stopped
        assertEquals(SignStopReason.NEED_LOGIN, login.reason)
        assertEquals(1, client.signCalls)
        assertEquals(0, client.activeListCalls)
        assertTrue(session.expired)

        val c2 = FakeClient()
        c2.signResult = SignFetchResult.RateLimited("限流")
        val rate = repo(c2, FakeSession()).submitLocationSign(request()) as SignFlowResult.Stopped
        assertEquals(SignStopReason.RATE_LIMITED, rate.reason)
        assertEquals(1, c2.signCalls)
        assertEquals(0, c2.activeListCalls)

        val c3 = FakeClient()
        c3.signResult = SignFetchResult.NetworkError("网络异常（timeout）")
        val net = repo(c3, FakeSession()).submitLocationSign(request()) as SignFlowResult.Stopped
        assertEquals(SignStopReason.NETWORK, net.reason)
        assertTrue(net.message.contains("签到请求没发出去"))
        assertEquals(1, c3.signCalls)

        val c4 = FakeClient()
        c4.signResult = SignFetchResult.ParseFailed("回了网页")
        val parse = repo(c4, FakeSession()).submitLocationSign(request()) as SignFlowResult.Stopped
        assertEquals(SignStopReason.PARSE, parse.reason)
        assertEquals(0, c4.activeListCalls)
    }

    @Test
    fun `invalid input rejected before any request`(): Unit = runTest {
        val client = FakeClient()
        val repo = repo(client, FakeSession())

        val unsupported = repo.submitLocationSign(request(kind = SignKind.QRCODE)) as SignFlowResult.Rejected
        assertTrue(unsupported.message.contains("只支持定位签到"))

        val badCourse = repo.submitLocationSign(request(courseId = "abc")) as SignFlowResult.Rejected
        assertTrue(badCourse.message.contains("课程 ID"))

        val badCoord = repo.submitLocationSign(request(latitude = "91")) as SignFlowResult.Rejected
        assertTrue(badCoord.message.contains("-90"))

        assertEquals(0, client.preSignCalls + client.antiCheatCalls + client.signCalls + client.activeListCalls)
    }

    @Test
    fun `double submit second call returns busy and only one flow starts`(): Unit = runTest {
        val client = FakeClient()
        val session = FakeSession()
        val repo = repo(client, session)
        val gate = CompletableDeferred<Unit>()
        client.preSignGate = gate
        client.activeListResult = SignFetchResult.Ok(listOf(SignActivity(id = "123456", status = "已签到")))

        val first = async { repo.submitLocationSign(request()) }
        runCurrent()
        assertTrue(repo.submitting.value)
        assertEquals(1, client.preSignCalls)

        val second = repo.submitLocationSign(request())
        assertTrue(second is SignFlowResult.Busy)
        assertEquals(1, client.preSignCalls)
        assertEquals(0, client.signCalls)

        gate.complete(Unit)
        runCurrent()
        val result = first.await()
        assertTrue(result is SignFlowResult.Finished)
        assertEquals(1, client.preSignCalls)
        assertEquals(1, client.signCalls)
        assertFalse(repo.submitting.value)
    }
}