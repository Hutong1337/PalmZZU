package com.palmzzu.app.data.pickup.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PddLoginCodeTest {

    @Test
    fun `提取拼多多登录验证码`() {
        assertEquals("482910", extractPddSmsLoginCode("【拼多多】您的登录验证码为 482910，5分钟内有效，请勿泄露。"))
        assertEquals("123456", extractPddSmsLoginCode("【拼多多】验证码：123456"))
        assertEquals("8842", extractPddSmsLoginCode("验证码是8842，请及时填写"))
    }

    @Test
    fun `取件码短信与长订单号一律不误判为验证码`() {
        assertNull(extractPddSmsLoginCode("【菜鸟驿站】您的包裹已到，取件码 3-2-1024，凭验证码取件"))
        assertNull(extractPddSmsLoginCode("【拼多多】您的包裹已到驿站，取货码 A102 请及时取件"))
        assertNull(extractPddSmsLoginCode("【拼多多】您的订单已发货，请注意物流动态"))
        assertNull(extractPddSmsLoginCode("【拼多多】订单 20261221164237100101503980872 验证码提示"))
    }
}
